package com.stockpulse.events;

import java.util.UUID;

public record OrderCreatedEvent(UUID eventId, UUID orderId, UUID productId, int quantity) {}
