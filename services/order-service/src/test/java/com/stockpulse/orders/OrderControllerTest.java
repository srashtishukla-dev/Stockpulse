package com.stockpulse.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

    @BeforeEach
    void setUpStatusSummaries() {
        when(repository.countStatusSummary(eq(OrderStatus.PENDING), eq(OrderStatus.CONFIRMED),
                eq(OrderStatus.REJECTED)))
                .thenReturn(new OrderStatusCounts(0, 0, 0));
        when(repository.countStatusSummaryByCustomerId(any(UUID.class), eq(OrderStatus.PENDING),
                eq(OrderStatus.CONFIRMED), eq(OrderStatus.REJECTED)))
                .thenReturn(new OrderStatusCounts(0, 0, 0));
    }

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

    @Test
    void returnsFirstPageWithMetadataAndStableSort() {
        UUID customerId = UUID.randomUUID();
        Pageable[] requestedPage = new Pageable[1];
        when(repository.findAllByCustomerId(eq(customerId), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    requestedPage[0] = pageable;
                    return new PageImpl<>(List.of(order(customerId)), pageable, 41);
                });

        OrderDtos.OrderPageResponse response = controller.all(
                principal(customerId, "ROLE_CUSTOMER"), 0, 20, null);

        assertEquals(1, response.content().size());
        assertEquals(0, response.page());
        assertEquals(20, response.size());
        assertEquals(41, response.totalElements());
        assertEquals(3, response.totalPages());
        assertTrue(response.first());
        assertFalse(response.last());
        assertEquals(List.of(Sort.Order.desc("createdAt"), Sort.Order.desc("id")),
                requestedPage[0].getSort().stream().toList());
    }

    @Test
    void returnsLastPageMetadata() {
        UUID customerId = UUID.randomUUID();
        when(repository.findAllByCustomerId(eq(customerId), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    return new PageImpl<>(List.of(order(customerId)), pageable, 41);
                });

        OrderDtos.OrderPageResponse response = controller.all(
                principal(customerId, "ROLE_CUSTOMER"), 2, 20, null);

        assertEquals(2, response.page());
        assertEquals(3, response.totalPages());
        assertFalse(response.first());
        assertTrue(response.last());
    }

    @Test
    void returnsEmptyPageMetadata() {
        Pageable[] requestedPage = new Pageable[1];
        when(repository.findAll(any(Pageable.class))).thenAnswer(invocation -> {
            Pageable pageable = invocation.getArgument(0);
            requestedPage[0] = pageable;
            return new PageImpl<>(List.of(), pageable, 0);
        });

        OrderDtos.OrderPageResponse response = controller.all(
                principal(UUID.randomUUID(), "ROLE_ADMIN"), 0, 20, null);

        assertTrue(response.content().isEmpty());
        assertEquals(0, response.totalElements());
        assertEquals(0, response.totalPages());
        assertTrue(response.first());
        assertTrue(response.last());
    }

    @Test
    void acceptsMaximumPageSizeAndRejectsLargerOrInvalidPages() {
        UUID customerId = UUID.randomUUID();
        when(repository.findAllByCustomerId(eq(customerId), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    return new PageImpl<>(List.of(), pageable, 0);
                });

        OrderDtos.OrderPageResponse response = controller.all(
                principal(customerId, "ROLE_CUSTOMER"), 0, OrderController.MAX_PAGE_SIZE, null);

        assertEquals(OrderController.MAX_PAGE_SIZE, response.size());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.all(principal(customerId, "ROLE_CUSTOMER"), 0,
                        OrderController.MAX_PAGE_SIZE + 1, null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.all(principal(customerId, "ROLE_CUSTOMER"), -1, 20, null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> controller.all(principal(customerId, "ROLE_CUSTOMER"), 0, 0, null)).getStatusCode());
    }

    @Test
    void statusFilterRemainsScopedToAuthenticatedCustomer() {
        UUID customerId = UUID.randomUUID();
        UUID otherCustomerId = UUID.randomUUID();
        when(repository.countStatusSummaryByCustomerId(customerId, OrderStatus.PENDING,
                OrderStatus.CONFIRMED, OrderStatus.REJECTED)).thenReturn(new OrderStatusCounts(2, 3, 1));
        when(repository.findAllByCustomerIdAndStatus(eq(customerId), eq(OrderStatus.CONFIRMED),
                any(Pageable.class))).thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(2);
                    return new PageImpl<>(List.of(), pageable, 0);
                });

        OrderDtos.OrderPageResponse response = controller.all(
                principal(customerId, "ROLE_CUSTOMER"), 0, 20, OrderStatus.CONFIRMED);

        assertEquals(new OrderDtos.OrderStatusSummary(2, 3, 1), response.statusSummary());
        verify(repository).findAllByCustomerIdAndStatus(eq(customerId), eq(OrderStatus.CONFIRMED),
                any(Pageable.class));
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never())
                .findAllByCustomerIdAndStatus(eq(otherCustomerId), eq(OrderStatus.CONFIRMED),
                        any(Pageable.class));
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).findAll(any(Pageable.class));
    }

    @Test
    void adminCanFilterAllOrdersByStatus() {
        when(repository.findAllByStatus(eq(OrderStatus.REJECTED), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    return new PageImpl<>(List.of(), pageable, 0);
                });

        controller.all(principal(UUID.randomUUID(), "ROLE_ADMIN"), 0, 20, OrderStatus.REJECTED);

        verify(repository).findAllByStatus(eq(OrderStatus.REJECTED), any(Pageable.class));
    }

    private static OrderEntity order(UUID customerId) {
        OrderEntity order = new OrderEntity(customerId, UUID.randomUUID(), 1);
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        return order;
    }

    private static Jwt principal(UUID userId, String role) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("test-token").header("alg", "none")
                .subject(userId.toString()).claim("roles", List.of(role))
                .issuedAt(now).expiresAt(now.plusSeconds(60)).build();
    }
}
