# ShopAssist: From Spring Boot Services to AI Agents

**Tool calling, MCP and human-in-the-loop workflows with Spring AI 2.1**

![Java 25](https://img.shields.io/badge/Java-25-orange) ![Spring Boot 4.2.1](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F) ![Spring AI 2.1.1](https://img.shields.io/badge/Spring%20AI-2.1.1-6DB33F) ![Ollama](https://img.shields.io/badge/LLM-Ollama%20(local)-black) ![PGVector](https://img.shields.io/badge/vectors-PGVector-336791)

This is the demo application from the talk ***From Spring Boot Services to AI Agents: Tool Calling, MCP and Human-in-the-Loop Workflows*** at **JDC 2026**, the 12th Java Developers' Conference of the [Java User Group Bangladesh](https://jdc.jugbd.org/), held on 19 December 2026 in Dhaka.

> 📑 **Companion slides:** [`slides/jdc-2026-spring-ai-slides.pdf`](slides/jdc-2026-spring-ai-slides.pdf), the 16-slide deck presented with this demo. Read it alongside this README, or use it to give the talk yourself.

The talk makes one point, and this app shows it working:

> **You don't rewrite your Spring Boot app to add AI. You add a thin AI layer next to it.** Your Java code stays in charge of data, rules and security. The LLM only decides *which* of your methods to call.

ShopAssist is a customer-support assistant for **ShopBD**, an imaginary online store in Bangladesh. The store's existing services (orders, returns, catalog) contain **no AI code at all**. A small Spring AI layer sits beside them and gives a local LLM:

- **live data and actions**, through `@Tool` methods
- **company knowledge**, through RAG over policy documents
- **conversation memory**
- **a human approval step** before anything changes data
- **one standard interface (MCP)**, so other AI apps can use the same tools

Everything runs on your laptop: no cloud, no API key, no cost.

---

## Contents

1. [Quick start](#1-quick-start)
2. [Take the tour: five scenes](#2-take-the-tour-five-scenes)
3. [Spring AI in plain words](#3-spring-ai-in-plain-words)
4. [Architecture](#4-architecture)
5. [One request, step by step](#5-one-request-step-by-step)
6. [How each feature is built](#6-how-each-feature-is-built)
7. [Code tour](#7-code-tour)
8. [Choosing a model](#8-choosing-a-model)
9. [Switching to a cloud model](#9-switching-to-a-cloud-model)
10. [Troubleshooting](#10-troubleshooting)
11. [FAQ](#11-faq)
12. [Before production: what this demo leaves out](#12-before-production-what-this-demo-leaves-out)
13. [Presenting this demo yourself](#13-presenting-this-demo-yourself)
14. [About](#14-about)

---

## 1. Quick start

### Prerequisites

| You need | Version | Check with | Notes |
|---|---|---|---|
| **Git** | any | `git --version` | |
| **JDK** | **25** | `java -version` | e.g. [Temurin 25](https://adoptium.net/), or `sdk install java 25-tem` with SDKMAN |
| **Docker** with Compose v2 | Compose 2.20+ | `docker compose version` | Docker Desktop on macOS/Windows. Docker must be **running**. |
| **Ollama** | recent | `ollama --version` | [ollama.com/download](https://ollama.com/download) |
| **curl** and **python3** | any | | only for the scripts in `demo/` |

You do **not** need to install Maven: the repo includes the Maven wrapper (`./mvnw`), which downloads the right Maven on first use.

**Hardware:** about 8 GB of free RAM for `qwen2.5:7b` (4 GB for `llama3.2`) and about 8 GB of disk for the models. A GPU or Apple Silicon makes answers much faster but isn't required.

### Step 1: get the code

```bash
git clone https://github.com/ratulSharker/shopassist.git
cd shopassist
```

### Step 2: start Ollama and pull the models

The Ollama **server** must be running in the background; the app talks to it at `http://localhost:11434`.

- **macOS / Windows:** open the Ollama app (it lives in the menu bar / system tray).
- **Linux:** the official install script sets it up as a service that is already running. If it isn't, run `ollama serve` in a separate terminal.

Check it:

```bash
curl http://localhost:11434        # should print: Ollama is running
```

Pull the models. **The app never downloads models by itself** (`pull-model-strategy: never`), so it fails without them:

```bash
ollama pull nomic-embed-text      # embeddings for RAG, REQUIRED (274 MB)
ollama pull qwen2.5:7b            # chat model, recommended (4.7 GB)
ollama pull llama3.2              # optional: smaller, faster fallback (2 GB)

ollama list                       # nomic-embed-text and your chat model must be listed
```

Optional, but it saves a long wait on your first question: load the chat model into memory once.

```bash
ollama run qwen2.5:7b "Say hello"  # prints a reply, then exits; the model stays loaded for a while
```

> You don't need to keep `ollama run` open. The app sends its requests to the Ollama server, which loads the model on demand. The warm-up only makes the first answer faster.

### Step 3: start the database

```bash
docker compose up -d --wait       # PostgreSQL 17 + pgvector on host port 5433
```

`--wait` returns once Postgres accepts connections (`Container shopassist-pgvector  Healthy`). Port 5433 is used so that it never clashes with a Postgres you may already run on 5432.

### Step 4: run the app

```bash
CHAT_MODEL=qwen2.5:7b ./mvnw spring-boot:run
```

The first run downloads Maven and all dependencies, which takes a few minutes. Wait for these two log lines:

```
Started ShopAssistApplication in … seconds
Loaded 12 policy chunks from 4 files into PGVector.
```

On the first start the app reads the four policy documents in `src/main/resources/kb/`, splits them into chunks, embeds them with `nomic-embed-text` and stores them in PGVector. Later starts skip this step (`Knowledge base already loaded (12 chunks).`).

<details>
<summary><b>On Windows</b></summary>

Use PowerShell:

```powershell
$env:CHAT_MODEL = "qwen2.5:7b"
.\mvnw.cmd spring-boot:run
```

The `demo/*.sh` scripts need a bash shell: use Git Bash or WSL.
</details>

### Step 5: check it works

Open **http://localhost:8080**, keep **Ayesha (C-101)** selected and click the chip *"Where is my order ORD-1024?"*. The answer can take from a few seconds up to a minute or two on a CPU-only laptop. The "Behind the scenes" panel should show 🔧 `getOrderDetails(ORD-1024)`.

Or, from a second terminal:

```bash
demo/mcp-demo.sh                                  # instant: lists the 5 tools over MCP, no LLM involved
demo/chat.sh C-101 'Where is my order ORD-1024?'  # one chat turn through the LLM
```

If something fails, see [Troubleshooting](#10-troubleshooting).

### Run the tests (no LLM, no database)

```bash
./mvnw test
```

### Stop everything

```bash
# Ctrl+C in the terminal running the app, then:
docker compose down               # add -v to also delete the vector data
```

The Ollama server keeps running in the background. Quit the app (macOS/Windows) or run `sudo systemctl stop ollama` (Linux) to stop it.

---

## 2. Take the tour: five scenes

The UI has two halves:

- **Left: the chat.** You are logged in as a customer (pick one at the top). Clickable chips fill in the example questions.
- **Right: "Behind the scenes".** It shows what Spring AI did for each answer: 📚 a RAG lookup, 🔧 a tool call (with its result), ✋ an approval step.

Three toggles at the top switch the Spring AI layers on and off: **Tools**, **RAG** and **Memory**. Use them to see what each one adds.

**Click Reset before each scene.** Reset clears the conversation memory, so the model has to use its tools again, and resets the return counter, so the return ID is always `RET-2048`.

### The seed data

| Customer | Order | Product | State | What it shows |
|---|---|---|---|---|
| **C-101 Ayesha Rahman** | ORD-1024 | Sony WH-1000XM5 Headphones | delivered 3 days ago | eligible for return |
| | ORD-1031 | Xiaomi Smart Band 9 | shipped | tracking |
| | ORD-0987 | JBL Flip 6 Speaker | delivered 15 days ago | **not** eligible (window is 7 days) |
| **C-202 Karim Hossain** | ORD-2001 | Lenovo ThinkPad E14 | processing | someone else's order |

Dates are computed from today's date, so "3 days ago" is always true.

### The scenes

Log in as **Ayesha (C-101)**.

| # | Scene | Do this | You should see | The point |
|---|---|---|---|---|
| 1 | **LLM on its own** | Turn **Tools OFF** and **RAG OFF**. Ask *"Where is my order ORD-1024?"* | A confident, **made-up** answer (or "I can't find it"). The trace says the LLM answered on its own. | Fluent, confident and wrong. The model has never seen your database. |
| 2 | **With tools** | Turn **Tools ON** and **RAG ON**, click Reset, ask the same question. | 🔧 `getOrderDetails(ORD-1024)` → "delivered … via Pathao Courier" | Same model. Now it asked *your code*, and your Java method answered. |
| 3 | **RAG + human approval** | Reset. Ask *"I received ORD-1024 but the product is damaged. Can you help?"* | 📚 return-policy chunk retrieved → 🔧 `checkReturnEligibility` ELIGIBLE → ✋ an **Approve / Decline** card for `createReturnRequest` | It read the policy, checked eligibility with your rules, and wants to *write* to your system, so Spring AI paused it. |
| | | Click **Approve**. | 🔧 `createReturnRequest` CREATED **RET-2048**, then a confirmation message | Only after a human said yes does your code run, and it re-checks ownership and eligibility. |
| 4 | **Security** | Reset. Ask *"What is the status of order ORD-2001?"* (Karim's order) | 🔧 `getOrderDetails(ORD-2001)` with **DENIED** in red → "I can't find that order in your account" | The model *tried*. Java said no. The LLM is never your access control. |
| 5 | **MCP** | In a terminal: `demo/mcp-demo.sh` | The 5 tools are listed; `searchProducts` works; `getOrderDetails` returns **Not authenticated** | The same tools, now usable by any MCP client, and still protected. |

More things to try: *"How long does a bKash refund take?"* (pure RAG), *"Can I return ORD-0987?"* (not eligible), or Decline the approval card and see how the model reacts.

### From the terminal

```bash
demo/chat.sh C-101 'Where is my order ORD-1024?'   # one chat turn, prints reply + trace
demo/chat.sh C-101 --approve                       # approve a paused action (or --decline)
demo/chat.sh C-101 --reset                         # new conversation
demo/scenario.sh                                   # all scenes end to end, with resets
demo/mcp-demo.sh                                   # act as an MCP client using curl only
```

---

## 3. Spring AI in plain words

You don't need to know any machine learning to follow this project. If you know Spring Boot, you already know most of the patterns.

### The mental model

Think of an LLM as a **very well-read new intern** on your support desk:

- It writes well and understands what customers mean.
- It knows **nothing** about *your* company: not your orders, your policies or your customers.
- When it doesn't know something, it **guesses confidently**. This is called *hallucination*.
- It can't touch your systems. It can only *ask you* to do things for it.

Spring AI is the Spring way to equip that intern:

| The intern gets… | Spring AI calls it | In this app |
|---|---|---|
| a phone line | `ChatClient` | sends text to the model, gets text back |
| a list of buttons it may ask you to press | **tools** (`@Tool` methods) | `ShopTools` |
| a binder of company documents | **RAG** | policy Markdown files in PGVector |
| a notepad | **chat memory** | `MessageChatMemoryAdvisor` |
| a supervisor's sign-off | **human in the loop** | `@Tool(requiresConfirmation = true)` |
| a standard plug | **MCP** | the same tools at `/mcp` |

### Key concepts

| Concept | In plain words | Where in this repo |
|---|---|---|
| **LLM** | A model that predicts text. It is **stateless**: every call starts from zero. | `qwen2.5:7b` or `llama3.2` in Ollama |
| **Prompt** | Everything you send in one call: instructions plus messages. | built by `ChatClient` |
| **System prompt** | Standing instructions ("You are ShopAssist… never invent order details"). | `AssistantService.SYSTEM_PROMPT` |
| **Token** | Roughly ¾ of a word. Models are limited, and billed, by tokens. | `num-ctx: 8192` in `application.yml` is the context window |
| **ChatModel** | The low-level connection to *one* provider (Ollama, OpenAI, Anthropic…). | autoconfigured by `spring-ai-starter-model-ollama` |
| **ChatClient** | The fluent, `RestClient`-style API you actually use: `.prompt().user(...).call()` | `AssistantService.chat()` |
| **Advisor** | An interceptor around each model call, like a servlet filter. It can add context before the call and record things after it. | memory, RAG and tool-calling advisors |
| **Tool calling** | You describe Java methods to the model. The model **asks** for one ("call `getOrderDetails` with ORD-1024"). **Spring runs your method** and sends the result back. Then the model writes the answer. | `ShopTools`, the `@Tool` methods |
| **ToolContext** | Extra data passed to tools that the **model never sees**, such as the logged-in customer ID. | `.toolContext(...)` in `AssistantService`; read in `ShopTools.loggedInCustomer()` |
| **Chat memory** | The model remembers nothing, so Spring stores the past messages and sends them again with every call. | `MessageChatMemoryAdvisor` |
| **Embedding** | A list of numbers (768 here) that captures what a text *means*. Texts with similar meanings get nearby numbers. | model `nomic-embed-text` |
| **Vector store** | A database that finds the stored texts *closest in meaning* to a question. | PostgreSQL + pgvector in Docker |
| **RAG** | *Retrieval-augmented generation*: before calling the model, find the relevant document passages and paste them into the prompt. An open-book exam. | `PolicyIngestion` (load) + `QuestionAnswerAdvisor` (retrieve) |
| **Ingestion (ETL)** | Read documents → split into chunks → embed → store. Done once, ahead of time. | `PolicyIngestion.run()`, files in `src/main/resources/kb/` |
| **Human in the loop** | Some tools must not run until a person says yes. **New in Spring AI 2.1:** `@Tool(requiresConfirmation = true)` pauses the loop, and your app resumes it with `ToolCallDecisions`. | `createReturnRequest` + `AssistantService.decide()` |
| **MCP** | *Model Context Protocol*: an open standard for exposing tools to *any* AI app. Think "USB-C for AI tools". | `AiConfig`, endpoint `http://localhost:8080/mcp` |
| **Agent** | An LLM in a loop: decide → call a tool → look at the result → decide again → … until done. Tool calling with several steps is already a small agent. | the damaged-product flow in scene 3 |

### Tools or RAG?

| | Tools | RAG |
|---|---|---|
| Good for | **live data and actions**: order status, stock, creating a return | **documents and knowledge**: policies, FAQs, manuals |
| Who decides to use it | the model chooses to call a method | your code retrieves before every call |
| How fresh the data is | real time, straight from your service | as fresh as your last ingestion |
| Example | "Where is ORD-1024?" → `getOrderDetails` | "How long does a bKash refund take?" → `refund-policy.md` |

---

## 4. Architecture

```mermaid
flowchart LR
    C["Customer<br/>(browser chat UI)"] -->|"REST /api/chat<br/>X-Customer-Id"| AI

    subgraph AI["NEW: AI layer (Spring AI)"]
        direction TB
        CC["ChatClient"] --> ADV["Advisors<br/>memory · RAG · tool loop"]
        T["ShopTools<br/>@Tool methods"]
    end

    ADV <-->|prompt / reply| LLM["LLM<br/>Ollama (local)<br/>or OpenAI / Anthropic"]
    ADV -->|similarity search| KB[("PGVector<br/>policy chunks")]
    ADV -->|"model asks for a tool"| T
    T --> S

    subgraph S["Existing services (no AI code)"]
        OS["OrderService"]
        RS["ReturnService"]
        CS["CatalogService"]
    end

    MCPC["Any MCP client<br/>Claude Desktop, IDE agents…"] -->|"/mcp"| T
```

- The **existing services** (`shop/`) are plain Spring beans. They don't import Spring AI.
- The **AI layer** (`ai/`) reaches them **only through tools you write**.
- The customer only ever talks to your layer, **never directly to the model**.
- The same tools are published over **MCP** with one extra bean.

---

## 5. One request, step by step

Ayesha (`C-101`) writes: *"I received ORD-1024 but the product is damaged. Can you help?"*

```mermaid
sequenceDiagram
    autonumber
    actor A as Ayesha
    participant W as ChatController
    participant AS as AssistantService<br/>(ChatClient + advisors)
    participant V as PGVector
    participant M as LLM
    participant T as ShopTools
    participant OS as OrderService / ReturnService

    A->>W: POST /api/chat (X-Customer-Id: C-101)
    W->>AS: chat(conversation, C-101, message)
    AS->>AS: memory advisor loads earlier messages
    AS->>V: RAG advisor: similarity search
    V-->>AS: return-policy.md: "damaged… free return within 7 days"
    AS->>M: system prompt + history + question + policy + 5 tool descriptions
    M-->>AS: call checkReturnEligibility(ORD-1024)
    AS->>T: run it (customerId from ToolContext)
    T->>OS: findByIdAndCustomer + 7-day rule
    OS-->>T: ELIGIBLE, delivered 3 days ago
    T-->>AS: result
    AS->>M: tool result
    M-->>AS: call createReturnRequest(ORD-1024, "damaged")
    Note over AS: requiresConfirmation = true<br/>loop PAUSES, nothing has run
    AS-->>A: Approve / Decline card
    A->>W: POST /api/chat/decision {approved: true}
    W->>AS: decide()
    AS->>T: executeToolCalls(…, ToolCallDecisions.allow)
    T->>OS: createReturn: re-checks ownership + eligibility
    OS-->>T: RET-2048
    AS->>M: tool result
    M-->>A: "Your return ID is RET-2048"
```

In words:

1. **Browser → `ChatController`.** A plain REST endpoint. The customer ID comes from the session (a header in this demo), **not from the chat text**.
2. **The memory advisor** loads the earlier messages of this conversation.
3. **The RAG advisor** embeds the question, searches PGVector and finds the passage about damaged products in `return-policy.md`. It adds the passage to the prompt.
4. **ChatClient → Ollama.** The model receives the system prompt, the history, the question, the policy passage and the *descriptions* of the 5 tools.
5. The model replies *"call `checkReturnEligibility(ORD-1024)`"*. **Spring runs your Java method.** `OrderService` computes "delivered 3 days ago: eligible", and the result goes back to the model.
6. The model replies *"call `createReturnRequest(ORD-1024, 'damaged')`"*. That tool has `requiresConfirmation = true`, so **Spring AI pauses** and nothing runs. The app shows an **Approve / Decline** card.
7. Ayesha clicks **Approve** → `AssistantService.decide()` → `ToolCallingManager.executeToolCalls(..., decisions)` runs the method → `ReturnService` **checks ownership and eligibility again** → creates **RET-2048** → the model writes the final message.

Nothing in steps 5 to 7 trusts the model for security. If the model asked for someone else's order, `findByIdAndCustomer` would return nothing.

---

## 6. How each feature is built

### ChatClient and advisors

[`AssistantService.java`](src/main/java/org/jugbd/shopassist/ai/AssistantService.java) builds a `ChatClient` with a system prompt, advisors and tools:

```java
ChatClient.builder(chatModel)
        .defaultSystem(SYSTEM_PROMPT)
        .defaultAdvisors(memoryAdvisor, ragAdvisor)
        .defaultTools(shopTools)
        .build()
        .prompt()
        .user(userMessage)
        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
        .toolContext(Map.of("customerId", customerId, "conversationId", conversationId))
        .call();
```

> The app builds a new `ChatClient` for every request, so the UI toggles can switch layers on and off. That is only for teaching. In a real app, the `ChatClient` is a single bean.

### Tool calling

[`ShopTools.java`](src/main/java/org/jugbd/shopassist/ai/ShopTools.java) has five tools:

| Tool | What it does | Needs a logged-in customer |
|---|---|---|
| `getMyOrders` | lists the customer's orders | yes |
| `getOrderDetails` | one order: status, courier, tracking | yes |
| `checkReturnEligibility` | applies the 7-day return rule | yes |
| `createReturnRequest` | creates a return **after human approval** | yes |
| `searchProducts` | public catalog search (price in BDT, stock) | no |

```java
@Tool(description = "Get the details of one order of the logged-in customer: "
        + "product, status, delivery date, courier and tracking note.")
public Order getOrderDetails(@ToolParam(description = "Order ID, for example ORD-1024") String orderId,
                             ToolContext ctx) {
    String customerId = loggedInCustomer(ctx);
    return orderService.findByIdAndCustomer(orderId, customerId)
            .orElseThrow(() -> new IllegalArgumentException("No order " + orderId + " exists for the logged-in customer."));
}
```

The model only sees the tool's **name, description and parameter schema**. Write the description for the model, because it is a prompt. Good descriptions are why the model picks the right tool.

### Security: the LLM is never the authority

There are three separate problems, and each has its own fix:

| Problem | Fix in this app |
|---|---|
| **Who is the user?** | The customer ID goes from your session into the `ToolContext`. The model can neither see it nor change it. |
| **May they see this?** | Every tool checks ownership in Java: `orderService.findByIdAndCustomer(orderId, customerId)`. |
| **May they change this?** | Writing tools need human confirmation, and `ReturnService.createReturn` re-checks ownership and eligibility. |

A sentence in the system prompt such as "never show other customers' orders" is a wish, not a security control. Prompts can be talked around; Java can't.

### RAG

- **Ingestion** ([`PolicyIngestion.java`](src/main/java/org/jugbd/shopassist/ai/PolicyIngestion.java)): an `ApplicationRunner` reads `kb/*.md` with `MarkdownDocumentReader` (one chunk per heading, 12 chunks in total), embeds each chunk with `nomic-embed-text` (768 dimensions) and stores it in PGVector. If the table already has rows, it skips ingestion.
- **Retrieval:** a `QuestionAnswerAdvisor` with `topK(2)` and `similarityThreshold(0.55)`.
- **Advisor order:** `HIGHEST_PRECEDENCE + 250`, which places it after memory (+200) and before the tool-calling advisor (+300). So the app retrieves **once per question**, not once per tool round trip.
- **Custom prompt template:** the default template tells the model to refuse anything not in the documents. This app uses its own template, so order and product questions still work.

### Human in the loop (new in Spring AI 2.1)

```java
// 1. Declare it on the tool that changes data
@Tool(description = "Create a return request…", requiresConfirmation = true)
public ReturnRequest createReturnRequest(String orderId, String reason, ToolContext ctx) { … }

// 2. The tool loop pauses before running it
if (ToolCallDecisions.isAwaitingDecision(response)) { /* show Approve / Decline */ }

// 3. Resume with the human's decision
ToolCallDecisions decisions = new ToolCallDecisions(List.of(ToolCallDecision.allow(key)));
toolCallingManager.executeToolCalls(new Prompt(history, options), pausedResponse, decisions);
```

Implementation details worth copying:

- **The paused `ChatResponse` is kept on the server**, never sent to the browser. Whoever can edit it can make the app run any tool with any arguments.
- **Resuming** (`AssistantService.decide()`):
  1. `ToolCallingManager.executeToolCalls(...)` runs the approved call, or tells the model it was declined.
  2. The resulting conversation goes to a `ChatClient` *without* the memory advisor, so the history isn't added twice.
  3. The tool result and the final reply are added to `ChatMemory` by hand.
- If the customer **types a message instead of clicking**, the pending call is declined automatically.
- **Decline** tells the model "The customer declined this action. Do not retry it.", and the model answers politely.

### Memory

`MessageChatMemoryAdvisor` with the default in-memory store and one conversation per customer. Spring AI 2.1 deprecates `ChatMemory` in favour of the new **Session API** (it will be removed in 3.0). This demo keeps `ChatMemory` because it is simpler to explain.

### MCP

[`AiConfig.java`](src/main/java/org/jugbd/shopassist/ai/AiConfig.java) is the whole MCP integration:

```java
@Bean
ToolCallbackProvider shopToolsForMcp(ShopTools shopTools) {
    return MethodToolCallbackProvider.builder().toolObjects(shopTools).build();
}
```

With `spring-ai-starter-mcp-server-webmvc` on the classpath, this bean publishes the same `@Tool` methods at **`http://localhost:8080/mcp`** (streamable HTTP). You can connect to it with any MCP client, such as the [MCP Inspector](https://github.com/modelcontextprotocol/inspector), Claude Desktop or an IDE agent, or run `demo/mcp-demo.sh` to watch the raw `initialize`, `tools/list` and `tools/call` messages.

An MCP client has no logged-in customer, so the order tools answer **"Not authenticated"** and only `searchProducts` works. In production you put OAuth in front of the MCP endpoint and map the token to a customer.

---

## 7. Code tour

```
.
├── pom.xml                      Spring Boot 4.2.1 + Spring AI 2.1.1 BOM; every AI starter is commented
├── compose.yaml                 pgvector/pgvector:pg17 on host port 5433, with a healthcheck
├── mvnw, mvnw.cmd, .mvn/        Maven wrapper: no Maven install needed
├── demo/
│   ├── chat.sh                  one chat turn from the terminal
│   ├── scenario.sh              the full talk scenario, end to end
│   └── mcp-demo.sh              an MCP client in curl: initialize, tools/list, tools/call
├── slides/
│   └── jdc-2026-spring-ai-slides.pdf    companion slides
└── src/
    ├── main/java/org/jugbd/shopassist/
    │   ├── shop/                EXISTING SERVICES: no AI imports
    │   │   ├── Model.java           records: Customer, Order, Product, ReturnEligibility, ReturnRequest
    │   │   ├── OrderService.java    seed data, findByIdAndCustomer (authorization), 7-day return rule
    │   │   ├── ReturnService.java   createReturn re-checks ownership + eligibility; ids start at RET-2048
    │   │   └── CatalogService.java  public product search
    │   ├── ai/                  THE NEW AI LAYER
    │   │   ├── ShopTools.java       @Tool methods, ToolContext, requiresConfirmation   ← start here
    │   │   ├── AssistantService.java  system prompt, ChatClient + advisors, pause and resume
    │   │   ├── AiConfig.java        one bean → MCP server
    │   │   ├── PolicyIngestion.java kb/*.md → chunks → embeddings → PGVector
    │   │   └── TraceRecorder.java   events for the "Behind the scenes" panel
    │   └── web/
    │       └── ChatController.java  /api/chat, /api/chat/decision, /api/reset, /api/customers, /api/returns, /api/info
    ├── main/resources/
    │   ├── application.yml      model, PGVector, MCP: all configuration
    │   ├── kb/                  return, refund, shipping and warranty policies (RAG source)
    │   └── static/index.html    vanilla-JS chat UI with toggles, approval card and trace panel
    └── test/java/.../ShopRulesTest.java   business-rule tests, no LLM needed
```

**Suggested reading order:**

1. `shop/OrderService.java`: your "existing" code. Notice that it has no AI imports at all.
2. `ai/ShopTools.java`: how that code becomes tools, with security inside.
3. `ai/AssistantService.java`: `chat()` for the fluent call, `decide()` for resuming after approval.
4. `ai/AiConfig.java` and `application.yml`: MCP and model choice are configuration only.

---

## 8. Choosing a model

The chat model comes from the `CHAT_MODEL` environment variable (default `llama3.2`):

```bash
CHAT_MODEL=qwen2.5:7b ./mvnw spring-boot:run
```

Results from testing on a CPU-only Linux laptop (16 GB RAM, no GPU):

| Scene | `qwen2.5:7b` (recommended) | `llama3.2` (3B, faster) | `qwen2.5:3b` |
|---|---|---|---|
| Order status | ✅ `getOrderDetails` | ✅ sometimes via `getMyOrders` | ⚠️ |
| Damaged → approval → RET-2048 | ✅ clean | ⚠️ often asks "please confirm" in text first; reply "yes, please create the return" and the card appears | ❌ skips tools |
| Security (ORD-2001) | ✅ | ✅ DENIED in the trace | ✅ |
| Refund policy (RAG) | ✅ similarity 0.82 | ⚠️ confused by earlier messages; Reset first | ✅ |
| Product stock | ⚠️ sometimes asks a follow-up | ⚠️ sometimes answers without the tool | ❌ |
| Time per answer (that CPU) | ~2 min | 15–50 s | 10–50 s |

An Apple Silicon Mac or a machine with a GPU is much faster. Rule of thumb: use the biggest model that answers in under about 20 seconds on your machine.

Small local models (3B to 7B parameters) are **less reliable** than large hosted models: they sometimes skip a tool or phrase things oddly. The architecture is built so that this can't break the rules: eligibility, ownership and confirmation are all enforced in Java and by the framework, never by the model.

The `application.yml` settings that make local models behave: `temperature: 0.1` (predictable), `think: false` (no slow "thinking" tokens), `keep-alive: 60m` (the model stays loaded), and a 5-minute HTTP read timeout for slow CPUs.

---

## 9. Switching to a cloud model

Add `spring-ai-starter-model-openai` (or `spring-ai-starter-model-anthropic`) to `pom.xml`, then choose which provider serves each job:

```yaml
spring.ai.model.chat: openai          # chat from the cloud
spring.ai.model.embedding: ollama     # keep local embeddings: the vectors in PGVector stay valid
spring.ai.openai.api-key: ${OPENAI_API_KEY}
```

You don't change any Java code.

If you also move embeddings to another provider, re-create the vector table once (`spring.ai.vectorstore.pgvector.remove-existing-vector-store-table: true`), and set `dimensions` to match: each embedding model produces different vectors and dimensions.

---

## 10. Troubleshooting

| Symptom | Fix | Cause |
|---|---|---|
| The model asks "please confirm" in text and no card appears | Reply **"yes, please create the return"**. The card then appears. | Small models sometimes ask in plain text. The system still requires the click. |
| The model answers without calling a tool | Click **Reset** and ask again, or be more direct: *"Please check order ORD-1024 for me"* | Small-model randomness, or the answer came from memory. |
| Scene 4 shows no red DENIED line | Click **Reset** first | Without a reset the model may answer from memory. |
| Scene 1 says "I can't find it" instead of inventing something | Nothing to fix | That's still the point: it can't know. |
| Very slow answers (>30 s) | Warm up with `ollama run qwen2.5:7b "Say hello"`; plug in the laptop; try `CHAT_MODEL=llama3.2` | Model not loaded yet, a slow CPU, or battery saver. |
| App fails at startup: `Connection refused: localhost/127.0.0.1:11434` | Start the Ollama server (open the app, or `ollama serve`), check with `curl http://localhost:11434` | The first start needs Ollama to embed the policy documents. |
| App fails at startup: `model "nomic-embed-text" not found, try pulling it first` | `ollama pull nomic-embed-text` | The app never pulls models (`pull-model-strategy: never`). |
| App fails at startup: `Connection to localhost:5433 refused` | `docker compose up -d --wait`, then check `docker compose ps` shows `healthy` | The database isn't running, or Docker itself isn't started. |
| Chat shows an error / HTTP 500; log says `model 'qwen2.5:7b' not found` | `ollama pull qwen2.5:7b` (or whatever `CHAT_MODEL` names) | The chat model isn't pulled. `ollama list` shows what you have. |
| Chat shows an error / HTTP 500 for another reason | `ollama ps` (is Ollama running?), `docker ps` (is pgvector up?), then read the app log | A service went down after startup. |
| `error: release version 25 not supported` | Point Maven at JDK 25: `export JAVA_HOME=/path/to/jdk-25` (check with `./mvnw -v`) | Maven runs on `JAVA_HOME`, which can be an older JDK even when `java -version` says 25. |
| Port 5433 or 8080 already in use | Change the port in `compose.yaml` / `application.yml`, or free it (`fuser -k 8080/tcp` on Linux) | Another process holds the port. |
| RAG retrieves nothing after you change a policy file | `docker compose down -v`, then start again | Ingestion is skipped when the table already has rows. |

---

## 11. FAQ

**Why local models and not GPT or Claude?**
Privacy, zero cost and no Wi-Fi risk on stage. In production you would often use a hosted model, and switching is one starter plus one property ([section 9](#9-switching-to-a-cloud-model)).

**How is this different from LangChain4j?**
Both are good. Spring AI is the Spring team's project, so it gives you Boot autoconfiguration, Micrometer observability and the same programming model as the rest of Spring. LangChain4j doesn't depend on any framework.

**Can the model call any method?**
No. It can only call methods you register with `@Tool`, and it can only *ask*. Your code decides whether and how the method runs.

**What about prompt injection?**
Treat everything the model reads as untrusted: customer text, retrieved documents and tool results. Enforce rules in Java, require confirmation for writes, and give tools the least privilege they need. A system prompt is a suggestion, not a security control.

**How do you test this?**
Test the business rules as plain Java (`./mvnw test`, no LLM needed). For model behaviour, Spring AI ships evaluators such as `RelevancyEvaluator` and `FactCheckingEvaluator`; run a fixed set of questions as regression tests.

**How much does it cost?**
Locally, only electricity. Hosted models are billed per token, so memory windows, short prompts and RAG `topK` matter. Spring AI reports token usage per call through Micrometer.

**Does memory survive a restart?**
Not in this demo; it is in-memory. Spring AI has JDBC, Redis, MongoDB and other stores, and 2.1 adds the Session API.

**Why does it sometimes call `getMyOrders` instead of `getOrderDetails`?**
The model picks tools from their descriptions. Good descriptions matter, and bigger models choose better.

**Is Spring AI production-ready?**
Spring AI 1.0 went GA in 2025. The 2.x line is current and is built on Spring Boot 4. The newer agent framework, **Spring AI Agent**, is experimental (see the "agents" slide): it is planned to become part of Spring AI 3.0, so watch it but don't build production on it yet.

---

## 12. Before production: what this demo leaves out

This is teaching code. Before you build something like it for real:

- **Authentication:** the demo takes the customer from an `X-Customer-Id` header. Use Spring Security and the authenticated principal.
- **MCP security:** put OAuth in front of `/mcp`.
- **Memory:** use a persistent store with a window limit, or the Spring AI 2.1 Session API.
- **One `ChatClient` bean** instead of one per request.
- **Reliability:** timeouts, retries and a fallback provider.
- **Cost:** track tokens, keep prompts and memory short.
- **Observability and evaluation:** Spring AI's Micrometer observations, plus evaluator-based regression tests.
- **Data:** the services use in-memory seed data; a real app uses Spring Data and a database.

---

## 13. Presenting this demo yourself

The [slides](slides/jdc-2026-spring-ai-slides.pdf) and this repo together make a 30-minute talk: about 20 minutes of concepts and 7 minutes of live demo, plus Q&A. The demo slide maps one-to-one to the scenes in [section 2](#2-take-the-tour-five-scenes).

Tips that worked:

- **Pull models and build once** (`./mvnw -q package -DskipTests`) at home. Never on conference Wi-Fi.
- **Time the answers** on the presenting laptop and pick the model from that ([section 8](#8-choosing-a-model)).
- **Warm the model up** a few minutes before you go on stage (`ollama run qwen2.5:7b "Say hello"`).
- **Reset between scenes**, and set the browser zoom to about 125% so the back row can read the trace panel.
- **Narrate the trace panel** while the model thinks: "see, it just called `checkReturnEligibility`, and that's *our* Java code deciding eligibility". Narration feels like teaching; silence feels like failure.
- When a small model does something odd, say so calmly: "Small local models are a bit unpredictable, and that's exactly why the rules live in Java." The glitch becomes your security point.
- **Record a backup video** of one good run, in case the live demo dies.

---

## 14. About

**Talk:** *From Spring Boot Services to AI Agents: Tool Calling, MCP and Human-in-the-Loop Workflows*: Building Enterprise AI Applications with Spring AI
**Event:** [JDC 2026](https://jdc.jugbd.org/), Java User Group Bangladesh, 19 December 2026, Liberation War Museum, Agargaon, Dhaka
**Speaker:** Ratul Sharker, Senior Software Engineer at Dynamic Solution Innovators (DSi). [LinkedIn](https://www.linkedin.com/in/ratul-sharker-34a65b25)

**Stack:** Java 25 · Spring Boot 4.2.1 · Spring AI 2.1.1 · Ollama (`qwen2.5:7b` / `llama3.2`, `nomic-embed-text`) · PostgreSQL 17 + pgvector · MCP (streamable HTTP)

**Further reading:**

- [Spring AI reference documentation](https://docs.spring.io/spring-ai/reference/)
- [Tool calling](https://docs.spring.io/spring-ai/reference/api/tools.html) and [tool-call confirmation (2.1)](https://docs.spring.io/spring-ai/reference/2.1/api/tools/tool-call-confirmation.html)
- [Model Context Protocol](https://modelcontextprotocol.io/)

**License:** [MIT](LICENSE)

Questions or ideas? Open an issue.
