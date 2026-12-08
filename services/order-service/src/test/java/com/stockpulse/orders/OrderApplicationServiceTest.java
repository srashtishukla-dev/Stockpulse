package com.stockpulse.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stockpulse.events.OrderStatusUpdatedEvent;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderApplicationServiceTest {
    private final OrderRepository repository = mock(OrderRepository.class);
    private final OrderApplicationService service = new OrderApplicationService(repository);

    @Test
    void rejectsOrderCreationWithoutRequiredDetails() {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> service.create(null, productId, 1));
        assertThrows(IllegalArgumentException.class, () -> service.create(customerId, null, 1));
        assertThrows(IllegalArgumentException.class, () -> service.create(customerId, productId, 0));
        verifyNoInteractions(repository);
    }

    @Test
    void appliesTerminalStatusToPendingOrder() {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(UUID.randomUUID(), productId, 2);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));

        service.updateStatus(statusEvent(orderId, productId, 2, "CONFIRMED"));

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
    }

    @Test
    void acceptsDuplicateStatusButRejectsConflictingTerminalStatus() {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(UUID.randomUUID(), productId, 2);
        order.setStatus(OrderStatus.CONFIRMED);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));

        service.updateStatus(statusEvent(orderId, productId, 2, "CONFIRMED"));

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertThrows(IllegalStateException.class,
                () -> service.updateStatus(statusEvent(orderId, productId, 2, "REJECTED")));
    }

    @Test
    void rejectsUnknownOrdersAndInvalidStatuses() {
        UUID orderId = UUID.randomUUID();
        when(repository.findById(orderId)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(statusEvent(orderId, UUID.randomUUID(), 1, "CONFIRMED")));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(statusEvent(orderId, UUID.randomUUID(), 1, "PENDING")));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(statusEvent(orderId, UUID.randomUUID(), 1, "UNKNOWN")));
    }

    @Test
    void rejectsStatusEventWithoutEventId() {
        OrderStatusUpdatedEvent event = new OrderStatusUpdatedEvent(
                null, UUID.randomUUID(), UUID.randomUUID(), 1, "CONFIRMED");

        assertThrows(IllegalArgumentException.class, () -> service.updateStatus(event));
    }

    @Test
    void rejectsStatusEventWithOrderDetailsThatDoNotMatch() {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(UUID.randomUUID(), productId, 2);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));

        assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(statusEvent(orderId, UUID.randomUUID(), 2, "CONFIRMED")));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(statusEvent(orderId, productId, 3, "CONFIRMED")));
        assertEquals(OrderStatus.PENDING, order.getStatus());
    }

    private static OrderStatusUpdatedEvent statusEvent(UUID orderId, UUID productId, int quantity, String status) {
        return new OrderStatusUpdatedEvent(UUID.randomUUID(), orderId, productId, quantity, status);
    }
}
