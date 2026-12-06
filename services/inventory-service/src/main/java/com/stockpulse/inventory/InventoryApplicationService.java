package com.stockpulse.inventory;

import com.stockpulse.events.OrderCreatedEvent;
import com.stockpulse.events.OrderStatusUpdatedEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryApplicationService {
    private final ProductRepository products;
    private final ProcessedOrderRepository processedOrders;

    public InventoryApplicationService(ProductRepository products, ProcessedOrderRepository processedOrders) {
        this.products = products;
        this.processedOrders = processedOrders;
    }

    @Transactional
    public Product createProduct(String sku, String name, String category, BigDecimal price, int quantityOnHand) {
        try {
            return products.saveAndFlush(new Product(sku.trim(), name.trim(), category.trim(), price, quantityOnHand));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A product with this SKU already exists", ex);
        }
    }

    @Transactional
    public Product updateProduct(UUID productId, String sku, String name, String category, BigDecimal price) {
        Product product = products.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        product.updateDetails(sku.trim(), name.trim(), category.trim(), price);
        try {
            return products.saveAndFlush(product);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A product with this SKU already exists", ex);
        }
    }

    @Transactional
    public Product updateStock(UUID productId, int quantityOnHand) {
        Product product = products.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        product.setQuantityOnHand(quantityOnHand);
        return product;
    }

    @Transactional
    public void deleteProduct(UUID productId) {
        Product product = products.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        if (product.getQuantityOnHand() > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Set available quantity to zero before deleting this product");
        }
        products.delete(product);
    }

    @Transactional
    public void seedSampleProductsIfEmpty() {
        if (products.count() != 0) {
            return;
        }
        products.saveAll(List.of(
                new Product("ELEC-MSE-001", "Wireless Mouse", "Electronics", new BigDecimal("24.99"), 120),
                new Product("ELEC-KBD-002", "Mechanical Keyboard", "Electronics", new BigDecimal("89.99"), 75),
                new Product("ACCS-HUB-003", "USB-C Hub", "Accessories", new BigDecimal("49.99"), 45),
                new Product("ACCS-STND-004", "Laptop Stand", "Accessories", new BigDecimal("39.99"), 60),
                new Product("ELEC-MON-005", "Monitor 24-inch", "Electronics", new BigDecimal("179.99"), 30),
                new Product("AUD-HEAD-006", "Headphones", "Audio", new BigDecimal("79.99"), 90),
                new Product("ELEC-CAM-007", "Webcam HD", "Electronics", new BigDecimal("59.99"), 40),
                new Product("STOR-USB-008", "USB Flash Drive", "Storage", new BigDecimal("14.99"), 150)
        ));
    }

    @Transactional(readOnly = true)
    public InventoryDtos.InventoryAnalyticsResponse analytics() {
        List<Product> inventory = products.findAll();
        long stockUnits = inventory.stream().mapToLong(Product::getQuantityOnHand).sum();
        long lowStock = inventory.stream()
                .filter(product -> product.getQuantityOnHand() > 0 && product.getQuantityOnHand() <= 10).count();
        long outOfStock = inventory.stream().filter(product -> product.getQuantityOnHand() == 0).count();
        BigDecimal value = inventory.stream()
                .map(product -> product.getPrice().multiply(BigDecimal.valueOf(product.getQuantityOnHand())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new InventoryDtos.InventoryAnalyticsResponse(
                inventory.size(), stockUnits, lowStock, outOfStock, value);
    }

    @Transactional
    public OrderStatusUpdatedEvent processOrder(OrderCreatedEvent event) {
        if (event == null || event.orderId() == null) {
            throw new IllegalArgumentException("Order-created event must include an order ID");
        }
        if (event.productId() == null || event.quantity() <= 0) {
            throw new IllegalArgumentException("Order-created event must include a product and positive quantity");
        }

        var existing = processedOrders.findById(event.orderId());
        if (existing.isPresent()) {
            ProcessedOrder previous = existing.get();
            return statusEvent(previous.getOrderId(), previous.getProductId(),
                    previous.getQuantity(), previous.getStatus());
        }

        String status = "REJECTED";
        Product product = products.findByIdForUpdate(event.productId()).orElse(null);
        if (product != null && product.getQuantityOnHand() >= event.quantity()) {
            product.setQuantityOnHand(product.getQuantityOnHand() - event.quantity());
            status = "CONFIRMED";
        }

        ProcessedOrder receipt = processedOrders.save(
                new ProcessedOrder(event.orderId(), event.productId(), event.quantity(), status));
        return statusEvent(receipt.getOrderId(), receipt.getProductId(), receipt.getQuantity(), receipt.getStatus());
    }

    private OrderStatusUpdatedEvent statusEvent(UUID orderId, UUID productId, int quantity, String status) {
        return new OrderStatusUpdatedEvent(UUID.randomUUID(), orderId, productId, quantity, status);
    }
}
