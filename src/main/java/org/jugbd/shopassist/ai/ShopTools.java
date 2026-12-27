package org.jugbd.shopassist.ai;

import java.util.List;

import org.jugbd.shopassist.shop.CatalogService;
import org.jugbd.shopassist.shop.Model.Order;
import org.jugbd.shopassist.shop.Model.Product;
import org.jugbd.shopassist.shop.Model.ReturnEligibility;
import org.jugbd.shopassist.shop.Model.ReturnRequest;
import org.jugbd.shopassist.shop.OrderService;
import org.jugbd.shopassist.shop.ReturnService;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * The bridge between the LLM and our existing services.
 *
 * Each @Tool method becomes a "function" the model may ask us to call.
 * The model only sees the name, the description and the parameter schema.
 * WE run the method, in our JVM, with our security rules.
 */
@Component
public class ShopTools {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ShopTools.class);

    /** Keys we put into the ToolContext. The model can neither see nor change them. */
    public static final String CUSTOMER_ID = "customerId";
    public static final String CONVERSATION_ID = "conversationId";

    private final OrderService orderService;
    private final ReturnService returnService;
    private final CatalogService catalogService;
    private final TraceRecorder trace;

    public ShopTools(OrderService orderService, ReturnService returnService, CatalogService catalogService,
            TraceRecorder trace) {
        this.orderService = orderService;
        this.returnService = returnService;
        this.catalogService = catalogService;
        this.trace = trace;
    }

    @Tool(description = "List all orders of the logged-in customer with their status.")
    public List<Order> getMyOrders(ToolContext ctx) {
        String customerId = loggedInCustomer(ctx);
        List<Order> orders = orderService.ordersOf(customerId);
        record(ctx, "getMyOrders()", orders.size() + " orders for " + customerId);
        return orders;
    }

    @Tool(description = "Get the details of one order of the logged-in customer: product, status, delivery date, courier and tracking note.")
    public Order getOrderDetails(@ToolParam(description = "Order ID, for example ORD-1024") String orderId,
            ToolContext ctx) {
        String customerId = loggedInCustomer(ctx);
        // Authorization happens HERE, in Java, not in the prompt.
        Order order = orderService.findByIdAndCustomer(orderId, customerId).orElseThrow(() -> {
            record(ctx, "getOrderDetails(" + orderId + ")", "DENIED: order does not belong to " + customerId);
            return new IllegalArgumentException("No order " + orderId + " exists for the logged-in customer.");
        });
        record(ctx, "getOrderDetails(" + orderId + ")", order.status() + ", " + order.trackingNote());
        return order;
    }

    @Tool(description = "Check whether an order of the logged-in customer can be returned. Call this before creating a return request.")
    public ReturnEligibility checkReturnEligibility(
            @ToolParam(description = "Order ID, for example ORD-1024") String orderId, ToolContext ctx) {
        String customerId = loggedInCustomer(ctx);
        Order order = orderService.findByIdAndCustomer(orderId, customerId)
                .orElseThrow(() -> new IllegalArgumentException("No order " + orderId + " for the logged-in customer."));
        ReturnEligibility eligibility = orderService.checkReturnEligibility(order);
        record(ctx, "checkReturnEligibility(" + orderId + ")",
                (eligibility.eligible() ? "ELIGIBLE: " : "NOT ELIGIBLE: ") + eligibility.reason());
        return eligibility;
    }

    /**
     * requiresConfirmation = true (Spring AI 2.1): the tool-calling loop PAUSES before this runs.
     * The application must ask a human and resume with an explicit decision.
     */
    @Tool(description = "Create a return request for an eligible order of the logged-in customer. The customer will be asked to confirm.",
            requiresConfirmation = true)
    public ReturnRequest createReturnRequest(
            @ToolParam(description = "Order ID, for example ORD-1024") String orderId,
            @ToolParam(description = "Short reason for the return, for example 'product arrived damaged'") String reason,
            ToolContext ctx) {
        String customerId = loggedInCustomer(ctx);
        ReturnRequest request = returnService.createReturn(customerId, orderId, reason);
        record(ctx, "createReturnRequest(" + orderId + ")", "CREATED " + request.returnId());
        return request;
    }

    @Tool(description = "Search the product catalog for any question about products, prices or stock. Returns price in BDT and units in stock.")
    public List<Product> searchProducts(@ToolParam(description = "Product name or category, for example 'headphones'") String query,
            ToolContext ctx) {
        List<Product> products = catalogService.search(query);
        record(ctx, "searchProducts(" + query + ")", products.size() + " products found");
        return products;
    }

    private String loggedInCustomer(ToolContext ctx) {
        Object id = ctx == null ? null : ctx.getContext().get(CUSTOMER_ID);
        if (id == null) {
            throw new IllegalStateException("Not authenticated: this tool needs a logged-in customer.");
        }
        return id.toString();
    }

    private void record(ToolContext ctx, String title, String detail) {
        Object conversationId = ctx == null ? null : ctx.getContext().get(CONVERSATION_ID);
        if (conversationId == null) {
            log.info("MCP tool call {} -> {}", title, detail); // called by an external MCP client
            return;
        }
        trace.record(conversationId.toString(), "tool", title, detail);
    }
}
