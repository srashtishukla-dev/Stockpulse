package com.stockpulse.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products", uniqueConstraints = @UniqueConstraint(columnNames = "sku"))
public class Product {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false, unique = true, length = 80)
    private String sku;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 100)
    private String category;

    @Column(nullable = false, precision = 12, scale = 2,
            columnDefinition = "numeric(12,2) not null default 0.00")
    private BigDecimal price = BigDecimal.ZERO;

    @Column(nullable = false)
    private int quantityOnHand;

    @Column(nullable = false)
    private Instant createdAt;

    protected Product() {}

    public Product(String sku, String name, String category, BigDecimal price, int quantityOnHand) {
        if (quantityOnHand < 0) {
            throw new IllegalArgumentException("Quantity on hand cannot be negative");
        }
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.price = price;
        this.quantityOnHand = quantityOnHand;
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public BigDecimal getPrice() { return price; }
    public int getQuantityOnHand() { return quantityOnHand; }
    public Instant getCreatedAt() { return createdAt; }
    public void setQuantityOnHand(int quantityOnHand) {
        if (quantityOnHand < 0) {
            throw new IllegalArgumentException("Quantity on hand cannot be negative");
        }
        this.quantityOnHand = quantityOnHand;
    }
    public void updateDetails(String sku, String name, String category, BigDecimal price) {
        this.sku = sku;
        this.name = name;
        this.category = category;
        this.price = price;
    }
}
