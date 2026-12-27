package org.jugbd.shopassist.web;

import java.util.List;
import java.util.Map;

import org.jugbd.shopassist.ai.AssistantService;
import org.jugbd.shopassist.ai.AssistantService.ChatResult;
import org.jugbd.shopassist.ai.AssistantService.Layers;
import org.jugbd.shopassist.shop.Model.Customer;
import org.jugbd.shopassist.shop.Model.ReturnRequest;
import org.jugbd.shopassist.shop.OrderService;
import org.jugbd.shopassist.shop.ReturnService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A plain REST controller. The "logged-in customer" comes from a header here to keep the demo simple;
 * in a real app it would come from Spring Security (SecurityContextHolder / JWT).
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    public record ChatRequest(String message, Boolean tools, Boolean rag, Boolean memory) {
    }

    public record DecisionRequest(boolean approved) {
    }

    private final AssistantService assistant;
    private final OrderService orderService;
    private final ReturnService returnService;
    private final String model;

    public ChatController(AssistantService assistant, OrderService orderService, ReturnService returnService,
            @Value("${spring.ai.ollama.chat.options.model:unknown}") String model) {
        this.assistant = assistant;
        this.orderService = orderService;
        this.returnService = returnService;
        this.model = model;
    }

    @PostMapping("/chat")
    public ChatResult chat(@RequestHeader("X-Customer-Id") String customerId, @RequestBody ChatRequest request) {
        Layers layers = new Layers(!Boolean.FALSE.equals(request.tools()), !Boolean.FALSE.equals(request.rag()),
                !Boolean.FALSE.equals(request.memory()));
        return assistant.chat(conversationId(customerId), customerId, request.message(), layers);
    }

    @PostMapping("/chat/decision")
    public ChatResult decide(@RequestHeader("X-Customer-Id") String customerId, @RequestBody DecisionRequest request) {
        return assistant.decide(conversationId(customerId), request.approved());
    }

    @PostMapping("/reset")
    public Map<String, String> reset(@RequestHeader("X-Customer-Id") String customerId) {
        assistant.reset(conversationId(customerId));
        returnService.reset(); // so the rehearsal and the real demo both produce RET-2048
        return Map.of("status", "ok");
    }

    @GetMapping("/customers")
    public List<Customer> customers() {
        return orderService.customers();
    }

    @GetMapping("/returns")
    public List<ReturnRequest> returns() {
        return returnService.all();
    }

    @GetMapping("/info")
    public Map<String, String> info() {
        return Map.of("model", model);
    }

    /** One conversation per customer keeps the demo simple. */
    private static String conversationId(String customerId) {
        return "conv-" + customerId;
    }
}
