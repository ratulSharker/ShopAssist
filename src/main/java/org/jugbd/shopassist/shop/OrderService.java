package org.jugbd.shopassist.shop;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jugbd.shopassist.shop.Model.Customer;
import org.jugbd.shopassist.shop.Model.Order;
import org.jugbd.shopassist.shop.Model.OrderStatus;
import org.jugbd.shopassist.shop.Model.ReturnEligibility;
import org.springframework.stereotype.Service;

/**
 * Stand-in for the company's existing Order + Delivery services.
 * In real life this would call a database or another microservice.
 * The important part: authorization and business rules live HERE, in Java.
 */
@Service
public class OrderService {

    public static final int RETURN_WINDOW_DAYS = 7;

    private final Map<String, Customer> customers = Map.of(
            "C-101", new Customer("C-101", "Ayesha Rahman"),
            "C-202", new Customer("C-202", "Karim Hossain"));

    private final List<Order> orders;

    public OrderService() {
        LocalDate today = LocalDate.now();
        this.orders = List.of(
                new Order("ORD-1024", "C-101", "Sony WH-1000XM5 Headphones", 38500, OrderStatus.DELIVERED,
                        today.minusDays(6), today.minusDays(3), "Pathao Courier", "Delivered to customer"),
                new Order("ORD-1031", "C-101", "Xiaomi Smart Band 9", 4200, OrderStatus.SHIPPED,
                        today.minusDays(2), null, "RedX", "Out for delivery, expected tomorrow"),
                new Order("ORD-0987", "C-101", "JBL Flip 6 Speaker", 14900, OrderStatus.DELIVERED,
                        today.minusDays(20), today.minusDays(15), "Pathao Courier", "Delivered to customer"),
                new Order("ORD-2001", "C-202", "Lenovo ThinkPad E14", 98000, OrderStatus.PROCESSING,
                        today.minusDays(1), null, null, "Being packed at Dhaka warehouse"));
    }

    public List<Customer> customers() {
        return customers.values().stream().sorted((a, b) -> a.id().compareTo(b.id())).toList();
    }

    public Optional<Customer> customer(String customerId) {
        return Optional.ofNullable(customers.get(customerId));
    }

    public List<Order> ordersOf(String customerId) {
        return orders.stream().filter(o -> o.customerId().equals(customerId)).toList();
    }

    /** Returns the order ONLY if it belongs to the given customer. */
    public Optional<Order> findByIdAndCustomer(String orderId, String customerId) {
        return orders.stream()
                .filter(o -> o.orderId().equalsIgnoreCase(orderId.trim()))
                .filter(o -> o.customerId().equals(customerId))
                .findFirst();
    }

    /** A deterministic business rule. The LLM never decides this. */
    public ReturnEligibility checkReturnEligibility(Order order) {
        if (order.status() != OrderStatus.DELIVERED || order.deliveredOn() == null) {
            return new ReturnEligibility(order.orderId(), false,
                    "Order is " + order.status() + "; only delivered orders can be returned.");
        }
        long days = ChronoUnit.DAYS.between(order.deliveredOn(), LocalDate.now());
        if (days > RETURN_WINDOW_DAYS) {
            return new ReturnEligibility(order.orderId(), false,
                    "Delivered " + days + " days ago; the return window is " + RETURN_WINDOW_DAYS + " days.");
        }
        return new ReturnEligibility(order.orderId(), true,
                "Delivered " + days + " days ago, within the " + RETURN_WINDOW_DAYS + "-day return window.");
    }
}
