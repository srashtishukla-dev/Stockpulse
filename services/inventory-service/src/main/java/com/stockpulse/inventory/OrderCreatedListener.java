package com.stockpulse.inventory;

import com.stockpulse.events.OrderCreatedEvent;
import com.stockpulse.events.OrderStatusUpdatedEvent;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class OrderCreatedListener {
    private final InventoryApplicationService service;
    private final KafkaTemplate<String, Object> kafka;
    private final String statusTopic;

    public OrderCreatedListener(InventoryApplicationService service, KafkaTemplate<String, Object> kafka,
                                @Value("${app.kafka.order-status-topic}") String statusTopic) {
        this.service = service;
        this.kafka = kafka;
        this.statusTopic = statusTopic;
    }

    @KafkaListener(topics = "${app.kafka.order-created-topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onOrderCreated(OrderCreatedEvent event) throws Exception {
        OrderStatusUpdatedEvent result = service.processOrder(event);
        kafka.send(statusTopic, result.orderId().toString(), result).get(10, TimeUnit.SECONDS);
    }
}
