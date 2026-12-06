package com.stockpulse.orders;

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
        return repository.save(new OrderEntity(customerId, productId, quantity));
    }

    @Transactional
    public void updateStatus(UUID orderId, String status) {
        OrderStatus parsed;
        try {
            parsed = OrderStatus.valueOf(status);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("Unsupported order status: " + status, ex);
        }
        if (parsed == OrderStatus.PENDING) {
            throw new IllegalArgumentException("A processed order cannot return to PENDING");
        }
        OrderEntity order = repository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Cannot update an unknown order: " + orderId));
        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != parsed) {
            throw new IllegalStateException("Order already has a different terminal status");
        }
        order.setStatus(parsed);
    }
}
