package com.stockpulse.inventory;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockpulse.events.OrderCreatedEvent;
import com.stockpulse.events.OrderStatusUpdatedEvent;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class OrderCreatedListenerTest {
    private static final String STATUS_TOPIC = "order.status-updated";

    private final InventoryApplicationService service = mock(InventoryApplicationService.class);
    private final KafkaTemplate<String, Object> kafka = mock(KafkaTemplate.class);
    private final OrderCreatedListener listener = new OrderCreatedListener(service, kafka, STATUS_TOPIC);

    @Test
    void publishesProcessedStatusUsingTheOrderIdAsKafkaKey() throws Exception {
        UUID orderId = UUID.randomUUID();
        OrderCreatedEvent created = new OrderCreatedEvent(UUID.randomUUID(), orderId, UUID.randomUUID(), 2);
        OrderStatusUpdatedEvent updated = new OrderStatusUpdatedEvent(
                UUID.randomUUID(), orderId, created.productId(), created.quantity(), "CONFIRMED");
        when(service.processOrder(created)).thenReturn(updated);
        when(kafka.send(STATUS_TOPIC, orderId.toString(), updated))
                .thenReturn(CompletableFuture.completedFuture(null));

        listener.onOrderCreated(created);

        verify(kafka).send(STATUS_TOPIC, orderId.toString(), updated);
    }

    @Test
    void propagatesStatusPublicationFailureForKafkaRetry() {
        UUID orderId = UUID.randomUUID();
        OrderCreatedEvent created = new OrderCreatedEvent(UUID.randomUUID(), orderId, UUID.randomUUID(), 2);
        OrderStatusUpdatedEvent updated = new OrderStatusUpdatedEvent(
                UUID.randomUUID(), orderId, created.productId(), created.quantity(), "REJECTED");
        CompletableFuture<SendResult<String, Object>> failedSend = new CompletableFuture<>();
        failedSend.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(service.processOrder(created)).thenReturn(updated);
        when(kafka.send(STATUS_TOPIC, orderId.toString(), updated)).thenReturn(failedSend);

        assertThrows(ExecutionException.class, () -> listener.onOrderCreated(created));
    }
}
