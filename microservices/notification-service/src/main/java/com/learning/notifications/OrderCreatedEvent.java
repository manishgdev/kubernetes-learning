package com.learning.notifications;

public record OrderCreatedEvent(
        String orderId,
        String customer,
        String item,
        int quantity
) {}
