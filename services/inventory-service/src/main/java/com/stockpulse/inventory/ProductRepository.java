package com.stockpulse.inventory;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, UUID> {
    List<Product> findAllByOrderByNameAsc();

    @Query("""
            select count(p) as totalProducts,
                   coalesce(sum(p.quantityOnHand), 0) as totalStockUnits,
                   coalesce(sum(case when p.quantityOnHand > 0 and p.quantityOnHand <= 10
                       then 1 else 0 end), 0) as lowStockProducts,
                   coalesce(sum(case when p.quantityOnHand = 0 then 1 else 0 end), 0) as outOfStockProducts,
                   coalesce(sum(p.price * p.quantityOnHand), 0) as inventoryValue
            from Product p
            """)
    InventoryTotals inventoryTotals();

    @Query(value = """
            select p from Product p
            where (:search is null
                or lower(p.name) like lower(concat('%', :search, '%')) escape '!'
                or lower(p.sku) like lower(concat('%', :search, '%')) escape '!')
              and (:category is null or lower(p.category) = lower(:category))
              and (:stockStatus is null
                or (:stockStatus = 'IN_STOCK'
                    and p.quantityOnHand > 10)
                or (:stockStatus = 'LOW_STOCK'
                    and p.quantityOnHand between 1 and 10)
                or (:stockStatus = 'OUT_OF_STOCK'
                    and p.quantityOnHand = 0))
            """,
            countQuery = """
            select count(p) from Product p
            where (:search is null
                or lower(p.name) like lower(concat('%', :search, '%')) escape '!'
                or lower(p.sku) like lower(concat('%', :search, '%')) escape '!')
              and (:category is null or lower(p.category) = lower(:category))
              and (:stockStatus is null
                or (:stockStatus = 'IN_STOCK'
                    and p.quantityOnHand > 10)
                or (:stockStatus = 'LOW_STOCK'
                    and p.quantityOnHand between 1 and 10)
                or (:stockStatus = 'OUT_OF_STOCK'
                    and p.quantityOnHand = 0))
            """)
    Page<Product> searchProducts(@Param("search") String search,
                                 @Param("category") String category,
                                 @Param("stockStatus") String stockStatus,
                                 Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") UUID id);

    interface InventoryTotals {
        long getTotalProducts();
        long getTotalStockUnits();
        long getLowStockProducts();
        long getOutOfStockProducts();
        BigDecimal getInventoryValue();
    }
}
