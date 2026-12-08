package com.stockpulse.orders;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<OrderEntity, UUID> {
    Page<OrderEntity> findAllByCustomerId(UUID customerId, Pageable pageable);
    Page<OrderEntity> findAllByStatus(OrderStatus status, Pageable pageable);
    Page<OrderEntity> findAllByCustomerIdAndStatus(UUID customerId, OrderStatus status, Pageable pageable);
    java.util.Optional<OrderEntity> findByIdAndCustomerId(UUID id, UUID customerId);

    @Query("""
            select new com.stockpulse.orders.OrderStatusCounts(
                count(case when o.status = :pending then 1 else null end),
                count(case when o.status = :confirmed then 1 else null end),
                count(case when o.status = :rejected then 1 else null end))
            from OrderEntity o
            """)
    OrderStatusCounts countStatusSummary(@Param("pending") OrderStatus pending,
                                         @Param("confirmed") OrderStatus confirmed,
                                         @Param("rejected") OrderStatus rejected);

    @Query("""
            select new com.stockpulse.orders.OrderStatusCounts(
                count(case when o.status = :pending then 1 else null end),
                count(case when o.status = :confirmed then 1 else null end),
                count(case when o.status = :rejected then 1 else null end))
            from OrderEntity o
            where o.customerId = :customerId
            """)
    OrderStatusCounts countStatusSummaryByCustomerId(@Param("customerId") UUID customerId,
                                                     @Param("pending") OrderStatus pending,
                                                     @Param("confirmed") OrderStatus confirmed,
                                                     @Param("rejected") OrderStatus rejected);
}
