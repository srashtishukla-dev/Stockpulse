package com.stockpulse.orders;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {
    List<OrderEntity> findAllByOrderByCreatedAtDesc();
    List<OrderEntity> findAllByCustomerIdOrderByCreatedAtDesc(UUID customerId);
    java.util.Optional<OrderEntity> findByIdAndCustomerId(UUID id, UUID customerId);
}
