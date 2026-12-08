package com.stockpulse.orders;

import com.stockpulse.events.OrderStatusUpdatedEvent;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderApplicationService {
    private final OrderRepository repository;

    public OrderApplicationService(OrderRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public OrderEntity create(UUID customerId, UUID productId, int quantity) {
        if (customerId == null || productId == null || quantity < 1) {
            throw new IllegalArgumentException("An order requires a customer, product, and positive quantity");
        }
        return repository.save(new OrderEntity(customerId, productId, quantity));
    }

    @Transactional
    public void updateStatus(OrderStatusUpdatedEvent event) {
        if (event == null || event.eventId() == null || event.orderId() == null
                || event.productId() == null || event.quantity() <= 0) {
            throw new IllegalArgumentException("Order status event must include valid order details");
        }

        OrderStatus parsed;
        try {
            parsed = OrderStatus.valueOf(event.status());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("Unsupported order status: " + event.status(), ex);
        }
        if (parsed == OrderStatus.PENDING) {
            throw new IllegalArgumentException("A processed order cannot return to PENDING");
        }
        OrderEntity order = repository.findById(event.orderId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Cannot update an unknown order: " + event.orderId()));
        if (!order.getProductId().equals(event.productId()) || order.getQuantity() != event.quantity()) {
            throw new IllegalArgumentException("Order status event details do not match the saved order");
        }
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != parsed) {
            throw new IllegalStateException("Order already has a different terminal status");
        }
        order.setStatus(parsed);
    }
}
