package com.stockpulse.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@DataJpaTest
class ProductRepositoryTest {
    @Autowired
    private ProductRepository repository;

    @Autowired
    private ProcessedOrderRepository processedOrders;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        repository.saveAll(List.of(
                new Product("ELEC-MOUSE", "Wireless Mouse", "Electronics", new BigDecimal("25.00"), 8),
                new Product("ELEC-KEYBOARD", "Wireless Keyboard", "Electronics", new BigDecimal("75.00"), 0),
                new Product("AUDIO-MOUSE", "Studio Mouse", "Audio", new BigDecimal("35.00"), 25),
                new Product("OFFICE-STAND", "Adjustable Stand", "Office", new BigDecimal("45.00"), 12)));
        repository.flush();
    }

    @Test
    void searchesNameAndSkuAndCombinesCategoryAndStockStatusFilters() {
        Page<Product> byName = repository.searchProducts("wireless", "electronics", StockStatus.LOW_STOCK.name(),
                PageRequest.of(0, 20));
        Page<Product> bySku = repository.searchProducts("elec-key", null, StockStatus.OUT_OF_STOCK.name(),
                PageRequest.of(0, 20));

        assertEquals(List.of("Wireless Mouse"), byName.getContent().stream().map(Product::getName).toList());
        assertEquals(1, byName.getTotalElements());
        assertEquals(List.of("Wireless Keyboard"), bySku.getContent().stream().map(Product::getName).toList());
        assertEquals(1, bySku.getTotalElements());
    }

    @Test
    void appliesStableNameSortingAndReturnsPageMetadata() {
        Page<Product> result = repository.searchProducts(null, null, null,
                PageRequest.of(1, 1, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id"))));

        assertEquals(List.of("Studio Mouse"), result.getContent().stream().map(Product::getName).toList());
        assertEquals(1, result.getNumber());
        assertEquals(1, result.getSize());
        assertEquals(4, result.getTotalElements());
        assertEquals(4, result.getTotalPages());
    }

    @Test
    void aggregatesInventoryAnalyticsInTheDatabase() {
        ProductRepository.InventoryTotals totals = repository.inventoryTotals();

        assertEquals(4, totals.getTotalProducts());
        assertEquals(45, totals.getTotalStockUnits());
        assertEquals(1, totals.getLowStockProducts());
        assertEquals(1, totals.getOutOfStockProducts());
        assertEquals(0, new BigDecimal("1615.00").compareTo(totals.getInventoryValue()));
    }

    @Test
    void returnsZeroTotalsForAnEmptyInventory() {
        repository.deleteAll();

        ProductRepository.InventoryTotals totals = repository.inventoryTotals();

        assertEquals(0, totals.getTotalProducts());
        assertEquals(0, totals.getTotalStockUnits());
        assertEquals(0, totals.getLowStockProducts());
        assertEquals(0, totals.getOutOfStockProducts());
        assertEquals(0, BigDecimal.ZERO.compareTo(totals.getInventoryValue()));
    }

    @Test
    void classifiesStockStatusAtEveryThresholdBoundary() {
        repository.deleteAll();
        List<Product> products = repository.saveAll(List.of(
                new Product("STOCK-0", "Out", "Test", BigDecimal.ONE, 0),
                new Product("STOCK-1", "Low start", "Test", BigDecimal.ONE, 1),
                new Product("STOCK-10", "Low end", "Test", BigDecimal.ONE, 10),
                new Product("STOCK-11", "In stock", "Test", BigDecimal.ONE, 11)));

        assertEquals(List.of("OUT_OF_STOCK", "LOW_STOCK", "LOW_STOCK", "IN_STOCK"),
                products.stream().map(product -> InventoryDtos.ProductResponse.from(product).stockStatus()).toList());
        assertEquals(List.of(1, 10), repository.searchProducts(
                        null, null, StockStatus.LOW_STOCK.name(), PageRequest.of(0, 20))
                .getContent().stream().map(Product::getQuantityOnHand).sorted().toList());
        assertEquals(List.of(0), repository.searchProducts(
                        null, null, StockStatus.OUT_OF_STOCK.name(), PageRequest.of(0, 20))
                .getContent().stream().map(Product::getQuantityOnHand).toList());
        assertEquals(List.of(11), repository.searchProducts(
                        null, null, StockStatus.IN_STOCK.name(), PageRequest.of(0, 20))
                .getContent().stream().map(Product::getQuantityOnHand).toList());
    }

    @Test
    void reportsDuplicateSkuAsAConflict() {
        InventoryApplicationService service = new InventoryApplicationService(repository, processedOrders);
        service.createProduct("DUPLICATE-SKU", "First", "Test", BigDecimal.ONE, 1);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createProduct("DUPLICATE-SKU", "Second", "Test", BigDecimal.ONE, 1));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void reportsDuplicateSkuOnProductUpdateAsAConflict() {
        InventoryApplicationService service = new InventoryApplicationService(repository, processedOrders);
        Product first = service.createProduct("UPDATE-ONE", "First", "Test", BigDecimal.ONE, 1);
        service.createProduct("UPDATE-TWO", "Second", "Test", BigDecimal.ONE, 1);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.updateProduct(first.getId(), "UPDATE-TWO", "First", "Test", BigDecimal.ONE));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void searchesWildcardCharactersAsLiteralText() {
        repository.saveAll(List.of(
                new Product("FAB-100%", "100% Cotton", "Fabric", BigDecimal.ONE, 1),
                new Product("FAB-100X", "100X Cotton", "Fabric", BigDecimal.ONE, 1),
                new Product("ITEM_1", "Item_1", "Test", BigDecimal.ONE, 1),
                new Product("ITEMX1", "ItemX1", "Test", BigDecimal.ONE, 1)));

        assertEquals(List.of("100% Cotton"), repository.searchProducts(
                        "100!%", null, null, PageRequest.of(0, 20))
                .getContent().stream().map(Product::getName).toList());
        assertEquals(List.of("Item_1"), repository.searchProducts(
                        "item!_1", null, null, PageRequest.of(0, 20))
                .getContent().stream().map(Product::getName).toList());
    }
}
