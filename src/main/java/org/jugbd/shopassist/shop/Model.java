package org.jugbd.shopassist.shop;

import java.time.LocalDate;

/**
 * The "existing" e-commerce domain. Nothing here knows about AI.
 */
public final class Model {

    private Model() {
    }

    public enum OrderStatus { PROCESSING, SHIPPED, DELIVERED, CANCELLED }

    public record Customer(String id, String name) {
    }

    public record Order(
            String orderId,
            String customerId,
            String product,
            int priceBdt,
            OrderStatus status,
            LocalDate orderedOn,
            LocalDate deliveredOn,     // null until delivered
            String courier,
            String trackingNote) {
    }

    public record Product(String name, String category, int priceBdt, int inStock) {
    }

    public record ReturnEligibility(String orderId, boolean eligible, String reason) {
    }

    public record ReturnRequest(String returnId, String orderId, String customerId, String reason, String status) {
    }
}
