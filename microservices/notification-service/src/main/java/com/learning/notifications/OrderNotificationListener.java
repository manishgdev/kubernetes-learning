package com.learning.notifications;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderNotificationListener {
    private static final Logger log = LoggerFactory.getLogger(OrderNotificationListener.class);

    @KafkaListener(topics = "order-created", groupId = "notification-service")
    public void onOrderCreated(OrderCreatedEvent event) {
        log.info("NOTIFICATION: order={} customer={} item={} quantity={}",
                event.orderId(), event.customer(), event.item(), event.quantity());
    }
}
