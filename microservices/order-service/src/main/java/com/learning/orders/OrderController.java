package com.learning.orders;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderRepository repository;
    private final KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate;

    public OrderController(OrderRepository repository,
                           KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Order create(@RequestBody CreateOrderRequest request) {
        if (request.customer() == null || request.customer().isBlank()
                || request.item() == null || request.item().isBlank()
                || request.quantity() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "customer, item and a positive quantity are required");
        }

        Order saved = repository.save(new Order(
                null, request.customer(), request.item(), request.quantity(), "CREATED"));

        OrderCreatedEvent event = new OrderCreatedEvent(
                saved.id(), saved.customer(), saved.item(), saved.quantity());

        kafkaTemplate.send("order-created", saved.id(), event);
        return saved;
    }

    @GetMapping
    public List<Order> findAll() {
        return repository.findAll();
    }

    @GetMapping("/{id}")
    public Order findById(@PathVariable String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public record CreateOrderRequest(String customer, String item, int quantity) {}
}
