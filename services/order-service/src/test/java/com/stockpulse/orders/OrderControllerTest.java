package com.stockpulse.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockpulse.events.OrderCreatedEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class OrderControllerTest {
    private static final String TOPIC = "order.created";

    private final OrderRepository repository = mock(OrderRepository.class);
    private final OrderApplicationService service = mock(OrderApplicationService.class);
    private final KafkaTemplate<String, Object> kafka = mock(KafkaTemplate.class);
    private final OrderController controller = new OrderController(repository, service, kafka, TOPIC);

    @Test
    void publishesCreatedEventWithOrderKey() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(customerId, productId, 3);
        ReflectionTestUtils.setField(order, "id", orderId);
        when(service.create(customerId, productId, 3)).thenReturn(order);
        when(kafka.send(eq(TOPIC), eq(orderId.toString()), any(OrderCreatedEvent.class)))
                .thenReturn(CompletableFuture.<SendResult<String, Object>>completedFuture(null));

        OrderDtos.OrderResponse response = controller.create(
                new OrderDtos.CreateOrderRequest(productId, 3), principal(customerId, "ROLE_CUSTOMER"));

        assertEquals(orderId, response.id());
        assertEquals(OrderStatus.PENDING, response.status());
        verify(kafka).send(eq(TOPIC), eq(orderId.toString()), any(OrderCreatedEvent.class));
    }

    @Test
    void returnsServiceUnavailableWhenEventPublishingFails() {
        UUID orderId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        OrderEntity order = new OrderEntity(customerId, productId, 1);
        ReflectionTestUtils.setField(order, "id", orderId);
        when(service.create(customerId, productId, 1)).thenReturn(order);
        CompletableFuture<SendResult<String, Object>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(kafka.send(eq(TOPIC), eq(orderId.toString()), any(OrderCreatedEvent.class))).thenReturn(failed);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.create(new OrderDtos.CreateOrderRequest(productId, 1),
                        principal(customerId, "ROLE_CUSTOMER")));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    void customerOrderLookupIsScopedToAuthenticatedCustomer() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.byId(orderId, principal(customerId, "ROLE_CUSTOMER")));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(repository).findByIdAndCustomerId(orderId, customerId);
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).findById(orderId);
    }

    private static Jwt principal(UUID userId, String role) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("test-token").header("alg", "none")
                .subject(userId.toString()).claim("roles", List.of(role))
                .issuedAt(now).expiresAt(now.plusSeconds(60)).build();
    }
}
