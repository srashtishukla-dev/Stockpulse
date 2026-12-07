package com.stockpulse.orders;

import com.stockpulse.events.OrderCreatedEvent;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.KafkaException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static com.stockpulse.orders.OrderDtos.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository repository;
    private final OrderApplicationService service;
    private final KafkaTemplate<String, Object> kafka;
    private final String topic;

    public OrderController(OrderRepository repository, OrderApplicationService service,
                           KafkaTemplate<String, Object> kafka,
                           @Value("${app.kafka.order-created-topic}") String topic) {
        this.repository = repository;
        this.service = service;
        this.kafka = kafka;
        this.topic = topic;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(@Valid @RequestBody CreateOrderRequest request,
                                @AuthenticationPrincipal Jwt principal) {
        OrderEntity order = service.create(UUID.fromString(principal.getSubject()),
                request.productId(), request.quantity());
        try {
            kafka.send(topic, order.getId().toString(),
                    new OrderCreatedEvent(UUID.randomUUID(), order.getId(), order.getProductId(), order.getQuantity()))
                    .get(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Order was saved as PENDING but its inventory event could not be published", ex);
        } catch (ExecutionException | TimeoutException | KafkaException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Order was saved as PENDING but its inventory event could not be published", ex);
        }
        return OrderResponse.from(order);
    }

    @GetMapping
    public OrderPageResponse all(@AuthenticationPrincipal Jwt principal,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "20") int size,
                                 @RequestParam(required = false) OrderStatus status) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page number must be zero or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        UUID customerId = isAdmin(principal) ? null : UUID.fromString(principal.getSubject());
        Pageable pageable = PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<OrderEntity> result;
        if (customerId == null) {
            result = status == null
                    ? repository.findAll(pageable)
                    : repository.findAllByStatus(status, pageable);
        } else {
            result = status == null
                    ? repository.findAllByCustomerId(customerId, pageable)
                    : repository.findAllByCustomerIdAndStatus(customerId, status, pageable);
        }

        return OrderPageResponse.from(result, statusSummary(customerId));
    }

    @GetMapping("/{id}")
    public OrderResponse byId(@PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
        var result = isAdmin(principal)
                ? repository.findById(id)
                : repository.findByIdAndCustomerId(id, UUID.fromString(principal.getSubject()));
        return result.map(OrderResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    private boolean isAdmin(Jwt principal) {
        List<String> roles = principal.getClaimAsStringList("roles");
        return roles != null && roles.contains("ROLE_ADMIN");
    }

    private OrderStatusSummary statusSummary(UUID customerId) {
        if (customerId == null) {
            return new OrderStatusSummary(repository.countByStatus(OrderStatus.PENDING),
                    repository.countByStatus(OrderStatus.CONFIRMED),
                    repository.countByStatus(OrderStatus.REJECTED));
        }
        return new OrderStatusSummary(repository.countByCustomerIdAndStatus(customerId, OrderStatus.PENDING),
                repository.countByCustomerIdAndStatus(customerId, OrderStatus.CONFIRMED),
                repository.countByCustomerIdAndStatus(customerId, OrderStatus.REJECTED));
    }
}
