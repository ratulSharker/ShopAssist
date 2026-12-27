package org.jugbd.shopassist.shop;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.jugbd.shopassist.shop.Model.Order;
import org.jugbd.shopassist.shop.Model.ReturnEligibility;
import org.jugbd.shopassist.shop.Model.ReturnRequest;
import org.springframework.stereotype.Service;

/** Stand-in for the existing Support/Returns service. */
@Service
public class ReturnService {

    private final OrderService orderService;
    private final AtomicInteger sequence = new AtomicInteger(2048);
    private final List<ReturnRequest> returns = new CopyOnWriteArrayList<>();

    public ReturnService(OrderService orderService) {
        this.orderService = orderService;
    }

    public ReturnRequest createReturn(String customerId, String orderId, String reason) {
        Order order = orderService.findByIdAndCustomer(orderId, customerId)
                .orElseThrow(() -> new IllegalArgumentException("Order " + orderId + " not found for this customer."));
        ReturnEligibility eligibility = orderService.checkReturnEligibility(order);
        if (!eligibility.eligible()) {
            throw new IllegalStateException("Order is not eligible for return: " + eligibility.reason());
        }
        ReturnRequest request = new ReturnRequest("RET-" + sequence.getAndIncrement(), order.orderId(), customerId,
                reason, "PICKUP_SCHEDULED");
        returns.add(request);
        return request;
    }

    public List<ReturnRequest> all() {
        return List.copyOf(returns);
    }

    public void reset() {
        returns.clear();
        sequence.set(2048);
    }
}
