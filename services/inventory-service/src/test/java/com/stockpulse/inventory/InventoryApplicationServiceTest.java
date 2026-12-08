package com.stockpulse.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.stockpulse.events.OrderCreatedEvent;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InventoryApplicationServiceTest {
    private final ProductRepository products = mock(ProductRepository.class);
    private final ProcessedOrderRepository receipts = mock(ProcessedOrderRepository.class);
    private final InventoryApplicationService service = new InventoryApplicationService(products, receipts);

    @Test
    void rejectsOrderWhenStockIsInsufficient() {
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(receipts.findById(orderId)).thenReturn(Optional.empty());
        when(products.findByIdForUpdate(productId)).thenReturn(Optional.of(
                new Product("SKU-1", "Keyboard", "Hardware", new BigDecimal("25.00"), 2)));
        when(receipts.save(any(ProcessedOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.processOrder(new OrderCreatedEvent(UUID.randomUUID(), orderId, productId, 3));

        assertEquals("REJECTED", result.status());
        verify(products, never()).save(any());
        verify(receipts).save(any(ProcessedOrder.class));
    }

    @Test
    void confirmsOrderAndReducesStock() {
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Product product = new Product("SKU-2", "Mouse", "Hardware", new BigDecimal("15.00"), 5);
        when(receipts.findById(orderId)).thenReturn(Optional.empty());
        when(products.findByIdForUpdate(productId)).thenReturn(Optional.of(product));
        when(receipts.save(any(ProcessedOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.processOrder(new OrderCreatedEvent(UUID.randomUUID(), orderId, productId, 3));

        assertEquals("CONFIRMED", result.status());
        assertEquals(2, product.getQuantityOnHand());
    }

    @Test
    void redeliveredOrderReturnsSavedResultWithoutReservingStockAgain() {
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(receipts.findById(orderId)).thenReturn(Optional.of(
                new ProcessedOrder(orderId, productId, 2, "CONFIRMED")));

        var result = service.processOrder(new OrderCreatedEvent(UUID.randomUUID(), orderId, productId, 2));

        assertEquals("CONFIRMED", result.status());
        verify(products, never()).findByIdForUpdate(any());
        verify(receipts, never()).save(any());
    }

    @Test
    void rechecksReceiptAfterProductLockForConcurrentRedelivery() {
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Product product = new Product("SKU-LOCKED", "Mouse", "Hardware", new BigDecimal("15.00"), 5);
        ProcessedOrder receipt = new ProcessedOrder(orderId, productId, 2, "CONFIRMED");
        when(receipts.findById(orderId)).thenReturn(Optional.empty(), Optional.of(receipt));
        when(products.findByIdForUpdate(productId)).thenReturn(Optional.of(product));

        var result = service.processOrder(new OrderCreatedEvent(UUID.randomUUID(), orderId, productId, 2));

        assertEquals("CONFIRMED", result.status());
        assertEquals(5, product.getQuantityOnHand());
        verify(receipts, times(2)).findById(orderId);
        verify(receipts, never()).save(any());
    }

    @Test
    void createsAndUpdatesProductsWithPricesAndNonNegativeStock() {
        Product created = new Product("SKU-3", "Dock", "Accessories", new BigDecimal("79.99"), 4);
        when(products.saveAndFlush(any(Product.class))).thenReturn(created);

        Product result = service.createProduct(" SKU-3 ", " Dock ", " Accessories ",
                new BigDecimal("79.99"), 4);

        assertEquals("SKU-3", result.getSku());
        assertEquals(new BigDecimal("79.99"), result.getPrice());
        assertEquals(4, result.getQuantityOnHand());

        UUID productId = UUID.randomUUID();
        when(products.findByIdForUpdate(productId)).thenReturn(Optional.of(created));
        Product updated = service.updateStock(productId, 0);

        assertEquals(0, updated.getQuantityOnHand());
        assertThrows(IllegalArgumentException.class, () -> service.updateStock(productId, -1));
        assertEquals(0, updated.getQuantityOnHand());
    }

    @Test
    void seedsEightProductsOnlyWhenInventoryIsEmpty() {
        when(products.count()).thenReturn(0L);
        when(products.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Map<String, Integer> expectedQuantities = Map.of(
                "Wireless Mouse", 120,
                "Mechanical Keyboard", 75,
                "USB-C Hub", 45,
                "Laptop Stand", 60,
                "Monitor 24-inch", 30,
                "Headphones", 90,
                "Webcam HD", 40,
                "USB Flash Drive", 150);
        Map<String, String> expectedCategories = Map.of(
                "Wireless Mouse", "Electronics",
                "Mechanical Keyboard", "Electronics",
                "USB-C Hub", "Accessories",
                "Laptop Stand", "Accessories",
                "Monitor 24-inch", "Electronics",
                "Headphones", "Audio",
                "Webcam HD", "Electronics",
                "USB Flash Drive", "Storage");

        service.seedSampleProductsIfEmpty();

        verify(products).saveAll(argThat(seed -> {
            var sampleProducts = java.util.stream.StreamSupport.stream(seed.spliterator(), false).toList();
            return sampleProducts.size() == expectedQuantities.size()
                    && sampleProducts.stream().collect(java.util.stream.Collectors.toMap(
                    Product::getName, Product::getQuantityOnHand)).equals(expectedQuantities)
                    && sampleProducts.stream().collect(java.util.stream.Collectors.toMap(
                    Product::getName, Product::getCategory)).equals(expectedCategories)
                    && sampleProducts.stream().map(Product::getSku).collect(java.util.stream.Collectors.toSet()).size()
                    == expectedQuantities.size()
                    && sampleProducts.stream().allMatch(product -> product.getPrice().compareTo(BigDecimal.ZERO) > 0);
        }));

        reset(products);
        when(products.count()).thenReturn(8L);
        service.seedSampleProductsIfEmpty();
        verify(products, never()).saveAll(any());
    }
}
