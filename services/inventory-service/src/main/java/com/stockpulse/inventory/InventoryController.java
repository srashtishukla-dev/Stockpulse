package com.stockpulse.inventory;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static com.stockpulse.inventory.InventoryDtos.*;

@RestController
@RequestMapping("/api/products")
public class InventoryController {
    static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository repository;
    private final InventoryApplicationService service;

    public InventoryController(ProductRepository repository, InventoryApplicationService service) {
        this.repository = repository;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody CreateProductRequest request) {
        return ProductResponse.from(service.createProduct(request.sku(), request.name(),
                request.category(), request.price(), request.quantityOnHand()));
    }

    @GetMapping
    public List<ProductResponse> all() {
        return repository.findAllByOrderByNameAsc().stream().map(ProductResponse::from).toList();
    }

    @GetMapping("/page")
    public ProductPageResponse page(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String search,
                                    @RequestParam(required = false) String category,
                                    @RequestParam(required = false) StockStatus stockStatus) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page number must be zero or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (search != null && search.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search must be 160 characters or fewer");
        }
        if (category != null && category.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category must be 100 characters or fewer");
        }

        String normalizedSearch = search == null || search.isBlank() ? null
                : search.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        String normalizedCategory = category == null || category.isBlank() ? null : category.trim();
        Sort stableSort = Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id"));
        Page<Product> result = repository.searchProducts(normalizedSearch, normalizedCategory,
                stockStatus == null ? null : stockStatus.name(),
                PageRequest.of(page, size, stableSort));
        return ProductPageResponse.from(result);
    }

    @GetMapping("/admin/session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmAdminSession() {
    }

    @GetMapping("/admin/analytics")
    public InventoryAnalyticsResponse analytics() {
        return service.analytics();
    }

    @GetMapping("/{id}")
    public ProductResponse byId(@PathVariable UUID id) {
        return repository.findById(id).map(ProductResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
    }

    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateProductRequest request) {
        return ProductResponse.from(service.updateProduct(id, request.sku(), request.name(),
                request.category(), request.price()));
    }

    @PutMapping("/{id}/stock")
    public ProductResponse updateStock(@PathVariable UUID id, @Valid @RequestBody UpdateStockRequest request) {
        return ProductResponse.from(service.updateStock(id, request.quantityOnHand()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.deleteProduct(id);
    }
}
