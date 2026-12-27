package com.learning.orders;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("orders")
public record Order(
        @Id String id,
        String customer,
        String item,
        int quantity,
        String status
) {}
