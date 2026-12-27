package org.jugbd.shopassist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.jugbd.shopassist.shop.OrderService;
import org.jugbd.shopassist.shop.ReturnService;
import org.junit.jupiter.api.Test;

/**
 * The business rules are plain Java and are tested without any LLM.
 * Whatever the model asks for, these rules decide.
 */
class ShopRulesTest {

    private final OrderService orders = new OrderService();
    private final ReturnService returns = new ReturnService(orders);

    @Test
    void customerCannotSeeAnotherCustomersOrder() {
        assertThat(orders.findByIdAndCustomer("ORD-2001", "C-101")).isEmpty();
        assertThat(orders.findByIdAndCustomer("ORD-2001", "C-202")).isPresent();
    }

    @Test
    void recentlyDeliveredOrderIsEligibleForReturn() {
        var order = orders.findByIdAndCustomer("ORD-1024", "C-101").orElseThrow();
        assertThat(orders.checkReturnEligibility(order).eligible()).isTrue();
    }

    @Test
    void oldOrderIsNotEligible() {
        var order = orders.findByIdAndCustomer("ORD-0987", "C-101").orElseThrow();
        assertThat(orders.checkReturnEligibility(order).eligible()).isFalse();
    }

    @Test
    void firstReturnGetsTheDemoReference() {
        assertThat(returns.createReturn("C-101", "ORD-1024", "damaged").returnId()).isEqualTo("RET-2048");
    }

    @Test
    void returnServiceRechecksEligibilityEvenIfTheModelSkippedIt() {
        assertThatThrownBy(() -> returns.createReturn("C-101", "ORD-0987", "damaged"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> returns.createReturn("C-101", "ORD-2001", "damaged"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
