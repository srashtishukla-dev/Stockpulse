package com.stockpulse.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
class OrderRepositoryTest {
    @Autowired
    private OrderRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsIndexForCustomerOrderHistory() {
        Integer indexCount = jdbcTemplate.queryForObject("""
                select count(*) from information_schema.indexes
                where table_name = 'ORDERS' and index_name = 'IDX_ORDERS_CUSTOMER_CREATED_ID'
                """, Integer.class);

        assertEquals(1, indexCount);
    }

    @Test
    void aggregatesOrderStatusesForAllOrdersAndOneCustomer() {
        UUID customerId = UUID.randomUUID();
        UUID otherCustomerId = UUID.randomUUID();
        repository.saveAll(List.of(
                order(customerId, OrderStatus.PENDING),
                order(customerId, OrderStatus.CONFIRMED),
                order(customerId, OrderStatus.REJECTED),
                order(otherCustomerId, OrderStatus.PENDING),
                order(otherCustomerId, OrderStatus.PENDING),
                order(otherCustomerId, OrderStatus.CONFIRMED)));
        repository.flush();

        assertEquals(new OrderStatusCounts(3, 2, 1),
                repository.countStatusSummary(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.REJECTED));
        assertEquals(new OrderStatusCounts(1, 1, 1),
                repository.countStatusSummaryByCustomerId(
                        customerId, OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.REJECTED));
        assertEquals(new OrderStatusCounts(0, 0, 0),
                repository.countStatusSummaryByCustomerId(
                        UUID.randomUUID(), OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.REJECTED));
    }

    private static OrderEntity order(UUID customerId, OrderStatus status) {
        OrderEntity order = new OrderEntity(customerId, UUID.randomUUID(), 1);
        order.setStatus(status);
        return order;
    }
}
