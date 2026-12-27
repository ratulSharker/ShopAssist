package org.jugbd.shopassist.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Service;

/**
 * The AI layer. It sits NEXT TO the existing services and talks to them only through ShopTools.
 */
@Service
public class AssistantService {

    static final String SYSTEM_PROMPT = """
            You are ShopAssist, the customer support assistant of ShopBD, an online store in Bangladesh.
            The customer is already logged in. Never ask for their name or customer ID.
            Rules:
            - Use the tools to look up orders, products and returns. Never invent order details.
            - If a tool says an order was not found, say you cannot find that order in the customer's account.
            - Answer policy questions (returns, refunds, delivery, warranty) from the store policy excerpts.
            - Answer the latest question. Earlier messages are only background.
            - For a damaged or unwanted product: first call checkReturnEligibility. Only if it is eligible,
              call createReturnRequest. The system asks the customer to confirm, so do not ask yourself.
            - After createReturnRequest succeeds, tell the customer the return ID (for example RET-2048).
            - Keep answers short and friendly: at most 3 sentences. Prices are in BDT.
            """;

    /** RAG template: our own, so that non-policy questions are not refused. */
    static final PromptTemplate RAG_TEMPLATE = new PromptTemplate("""
            {query}

            Store policy excerpts (use them only if they are relevant to the question):
            ---------------------
            {question_answer_context}
            ---------------------
            """);

    /** Which "layers" are switched on. The UI toggles these to show the talk's progression. */
    public record Layers(boolean tools, boolean rag, boolean memory) {
        public static final Layers ALL = new Layers(true, true, true);
    }

    public record PendingAction(String toolName, String arguments) {
    }

    public record ChatResult(String reply, List<TraceRecorder.Event> events, PendingAction pending, long millis) {
    }

    /** A paused reply waiting for a human decision. Kept server-side: the browser cannot tamper with it. */
    private record Paused(ChatResponse response, List<String> toolCallKeys, String customerId) {
    }

    private final ChatModel chatModel;
    private final ChatMemory chatMemory;
    private final VectorStore vectorStore;
    private final ShopTools shopTools;
    private final ToolCallingManager toolCallingManager;
    private final TraceRecorder trace;
    private final Map<String, Paused> paused = new ConcurrentHashMap<>();

    public AssistantService(ChatModel chatModel, ChatMemory chatMemory, VectorStore vectorStore, ShopTools shopTools,
            ToolCallingManager toolCallingManager, TraceRecorder trace) {
        this.chatModel = chatModel;
        this.chatMemory = chatMemory;
        this.vectorStore = vectorStore;
        this.shopTools = shopTools;
        this.toolCallingManager = toolCallingManager;
        this.trace = trace;
    }

    // ------------------------------------------------------------------ chat

    public ChatResult chat(String conversationId, String customerId, String userMessage, Layers layers) {
        long start = System.currentTimeMillis();
        if (paused.containsKey(conversationId)) {
            // The customer typed instead of clicking Confirm/Cancel: treat it as "no".
            decide(conversationId, false);
            trace.drain(conversationId);
        }

        ChatClientResponse response = assistant(layers).prompt()
                .user(userMessage)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                // Identity comes from OUR session, never from the model:
                .toolContext(toolContext(conversationId, customerId))
                .call()
                .chatClientResponse();

        recordRetrievedDocuments(conversationId, response);
        return toResult(conversationId, customerId, response.chatResponse(), start);
    }

    /** Builds the ChatClient for the selected layers. In a real app this would be one bean. */
    private ChatClient assistant(Layers layers) {
        List<Advisor> advisors = new ArrayList<>();
        if (layers.memory()) {
            advisors.add(MessageChatMemoryAdvisor.builder(chatMemory).build());
        }
        if (layers.rag()) {
            advisors.add(QuestionAnswerAdvisor.builder(vectorStore)
                    .searchRequest(SearchRequest.builder().topK(2).similarityThreshold(0.55).build())
                    .promptTemplate(RAG_TEMPLATE)
                    // after memory, before the tool-calling loop: retrieve once per question
                    .order(Ordered.HIGHEST_PRECEDENCE + 250)
                    .build());
        }
        ChatClient.Builder builder = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(advisors);
        if (layers.tools()) {
            builder.defaultTools(shopTools);
        }
        return builder.build();
    }

    // ------------------------------------------------------- human in the loop

    /** Resume a paused tool call with the human's decision (Spring AI 2.1 ToolCallDecisions). */
    public ChatResult decide(String conversationId, boolean approved) {
        long start = System.currentTimeMillis();
        Paused p = paused.remove(conversationId);
        if (p == null) {
            return new ChatResult("Nothing is waiting for confirmation.", List.of(), null, 0);
        }
        Map<String, Object> toolContext = toolContext(conversationId, p.customerId());

        ToolCallDecisions decisions = new ToolCallDecisions(p.toolCallKeys().stream()
                .map(key -> approved ? ToolCallDecision.allow(key)
                        : ToolCallDecision.deny(key, "The customer declined this action. Do not retry it."))
                .toList());
        trace.record(conversationId, "approval", approved ? "Customer APPROVED" : "Customer DECLINED",
                String.join(", ", p.toolCallKeys()));

        // 1. Run (or refuse) the paused tool calls.
        List<Message> history = new ArrayList<>(chatMemory.get(conversationId));
        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .toolCallbacks(List.of(ToolCallbacks.from(shopTools)))
                .toolContext(toolContext)
                .build();
        ToolExecutionResult executed = toolCallingManager.executeToolCalls(new Prompt(history, options), p.response(),
                decisions);
        List<Message> conversation = executed.conversationHistory();
        Message toolResults = conversation.getLast();

        // 2. Send the conversation, now ending with the tool results, back to the model.
        ChatResponse next = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultTools(shopTools)
                .build()
                .prompt()
                .messages(conversation)
                .toolContext(toolContext)
                .call()
                .chatResponse();

        // 3. Keep memory consistent: store the tool results and the model's follow-up.
        chatMemory.add(conversationId, toolResults);
        if (next != null && next.getResult() != null) {
            chatMemory.add(conversationId, next.getResult().getOutput());
        }
        return toResult(conversationId, p.customerId(), next, start);
    }

    public void reset(String conversationId) {
        paused.remove(conversationId);
        chatMemory.clear(conversationId);
        trace.drain(conversationId);
    }

    // ----------------------------------------------------------------- helpers

    private ChatResult toResult(String conversationId, String customerId, ChatResponse chatResponse, long start) {
        PendingAction pending = null;
        String reply = "";
        if (chatResponse != null && chatResponse.getResult() != null) {
            AssistantMessage output = chatResponse.getResult().getOutput();
            reply = output.getText() == null ? "" : output.getText().strip();
            if (ToolCallDecisions.isAwaitingDecision(chatResponse)) {
                List<String> keys = ToolCallDecisions.awaitingDecision(chatResponse);
                paused.put(conversationId, new Paused(chatResponse, keys, customerId));
                AssistantMessage.ToolCall call = output.getToolCalls().getFirst();
                pending = new PendingAction(call.name(), call.arguments());
                trace.record(conversationId, "approval", "PAUSED: " + call.name() + " needs confirmation",
                        call.arguments());
            }
        }
        return new ChatResult(reply, trace.drain(conversationId), pending, System.currentTimeMillis() - start);
    }

    @SuppressWarnings("unchecked")
    private void recordRetrievedDocuments(String conversationId, ChatClientResponse response) {
        Object docs = response.context().get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        if (docs instanceof List<?> list) {
            for (Document doc : (List<Document>) list) {
                String text = doc.getText() == null ? "" : doc.getText();
                String source = String.valueOf(doc.getMetadata().getOrDefault("source", "policy"));
                String score = doc.getScore() == null ? "" : String.format(" (similarity %.2f)", doc.getScore());
                trace.recordFirst(conversationId, "rag", "Retrieved: " + source + score,
                        text.length() > 220 ? text.substring(0, 220) + "…" : text);
            }
        }
    }

    private static Map<String, Object> toolContext(String conversationId, String customerId) {
        return Map.of(ShopTools.CUSTOMER_ID, customerId, ShopTools.CONVERSATION_ID, conversationId);
    }
}
