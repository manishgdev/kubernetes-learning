package com.learning.orders;

public record OrderCreatedEvent(
        String orderId,
        String customer,
        String item,
        int quantity
) {}
