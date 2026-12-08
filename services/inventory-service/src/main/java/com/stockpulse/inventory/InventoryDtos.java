package com.stockpulse.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

public final class InventoryDtos {
    private InventoryDtos() {}

    public record CreateProductRequest(@NotBlank @Size(max = 80) String sku,
                                       @NotBlank @Size(max = 160) String name,
                                       @NotBlank @Size(max = 100) String category, @NotNull @DecimalMin("0.00")
                                       @Digits(integer = 10, fraction = 2) BigDecimal price,
                                       @NotNull @Min(0) Integer quantityOnHand) {}
    public record UpdateProductRequest(@NotBlank @Size(max = 80) String sku,
                                       @NotBlank @Size(max = 160) String name,
                                       @NotBlank @Size(max = 100) String category, @NotNull @DecimalMin("0.00")
                                       @Digits(integer = 10, fraction = 2) BigDecimal price) {}
    public record UpdateStockRequest(@NotNull @Min(0) Integer quantityOnHand) {}
    public record ProductResponse(UUID id, String sku, String name, String category, BigDecimal price,
                                  int quantityOnHand, String stockStatus, Instant createdAt) {
        static ProductResponse from(Product product) {
            int quantity = product.getQuantityOnHand();
            String status = quantity == 0 ? "OUT_OF_STOCK" : quantity <= 10 ? "LOW_STOCK" : "IN_STOCK";
            return new ProductResponse(product.getId(), product.getSku(), product.getName(),
                    product.getCategory(), product.getPrice(), quantity, status, product.getCreatedAt());
        }
    }
    public record ProductPageResponse(List<ProductResponse> content, int page, int size,
                                      long totalElements, int totalPages) {
        static ProductPageResponse from(Page<Product> result) {
            return new ProductPageResponse(result.map(ProductResponse::from).getContent(),
                    result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
        }
    }
    public record InventoryAnalyticsResponse(long totalProducts, long totalStockUnits, long lowStockProducts,
                                             long outOfStockProducts, BigDecimal inventoryValue) {}
}
