package com.stockpulse.orders;

import com.stockpulse.events.OrderStatusUpdatedEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderStatusListener {
    private final OrderApplicationService service;

    public OrderStatusListener(OrderApplicationService service) {
        this.service = service;
    }

    @KafkaListener(topics = "${app.kafka.order-status-topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onStatusUpdated(OrderStatusUpdatedEvent event) {
        if (event == null || event.orderId() == null) {
            throw new IllegalArgumentException("Order status event must include an order ID");
        }
        service.updateStatus(event.orderId(), event.status());
    }
}
