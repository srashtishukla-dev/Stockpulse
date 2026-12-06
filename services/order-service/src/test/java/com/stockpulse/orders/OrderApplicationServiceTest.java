package com.stockpulse.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderApplicationServiceTest {
    private final OrderRepository repository = mock(OrderRepository.class);
    private final OrderApplicationService service = new OrderApplicationService(repository);

    @Test
    void appliesTerminalStatusToPendingOrder() {
        UUID orderId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(UUID.randomUUID(), UUID.randomUUID(), 2);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));

        service.updateStatus(orderId, "CONFIRMED");

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
    }

    @Test
    void acceptsDuplicateStatusButRejectsConflictingTerminalStatus() {
        UUID orderId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(UUID.randomUUID(), UUID.randomUUID(), 2);
        order.setStatus(OrderStatus.CONFIRMED);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));

        service.updateStatus(orderId, "CONFIRMED");

        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertThrows(IllegalStateException.class, () -> service.updateStatus(orderId, "REJECTED"));
    }

    @Test
    void rejectsUnknownOrdersAndInvalidStatuses() {
        UUID orderId = UUID.randomUUID();
        when(repository.findById(orderId)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.updateStatus(orderId, "CONFIRMED"));
        assertThrows(IllegalArgumentException.class, () -> service.updateStatus(orderId, "PENDING"));
        assertThrows(IllegalArgumentException.class, () -> service.updateStatus(orderId, "UNKNOWN"));
    }
}
