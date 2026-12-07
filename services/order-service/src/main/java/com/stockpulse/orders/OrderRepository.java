package com.stockpulse.orders;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {
    Page<OrderEntity> findAllByCustomerId(UUID customerId, Pageable pageable);
    Page<OrderEntity> findAllByStatus(OrderStatus status, Pageable pageable);
    Page<OrderEntity> findAllByCustomerIdAndStatus(UUID customerId, OrderStatus status, Pageable pageable);
    long countByStatus(OrderStatus status);
    long countByCustomerIdAndStatus(UUID customerId, OrderStatus status);
    java.util.Optional<OrderEntity> findByIdAndCustomerId(UUID id, UUID customerId);
}
