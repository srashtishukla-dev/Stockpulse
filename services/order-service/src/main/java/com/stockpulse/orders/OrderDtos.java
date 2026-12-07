package com.stockpulse.orders;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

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

    public record OrderStatusSummary(long pending, long confirmed, long rejected) {}

    public record OrderPageResponse(List<OrderResponse> content, int page, int size, long totalElements,
                                    int totalPages, boolean first, boolean last,
                                    OrderStatusSummary statusSummary) {
        static OrderPageResponse from(Page<OrderEntity> result, OrderStatusSummary statusSummary) {
            return new OrderPageResponse(result.map(OrderResponse::from).getContent(),
                    result.getNumber(), result.getSize(), result.getTotalElements(),
                    result.getTotalPages(), result.isFirst(), result.isLast(), statusSummary);
        }
    }
}
