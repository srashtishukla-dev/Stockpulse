package com.stockpulse.events;

import java.util.UUID;

public record OrderStatusUpdatedEvent(UUID eventId, UUID orderId, UUID productId, int quantity, String status) {}
