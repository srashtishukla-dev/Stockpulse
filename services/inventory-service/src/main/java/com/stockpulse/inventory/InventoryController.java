package com.stockpulse.inventory;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static com.stockpulse.inventory.InventoryDtos.*;

@RestController
@RequestMapping("/api/products")
public class InventoryController {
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
