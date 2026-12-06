package com.stockpulse.orders;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public final class OrderDtos {
    private OrderDtos() {}

    public record CreateOrderRequest(@NotNull UUID productId, @Min(1) int quantity) {}
    public record OrderResponse(UUID id, UUID productId, int quantity, OrderStatus status,
                                Instant createdAt, Instant updatedAt) {
        static OrderResponse from(OrderEntity order) {
            return new OrderResponse(order.getId(), order.getProductId(), order.getQuantity(),
                    order.getStatus(), order.getCreatedAt(), order.getUpdatedAt());
        }
    }
}
