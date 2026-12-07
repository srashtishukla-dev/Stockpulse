package com.stockpulse.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@DataJpaTest
class ProductRepositoryTest {
    @Autowired
    private ProductRepository repository;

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
}
