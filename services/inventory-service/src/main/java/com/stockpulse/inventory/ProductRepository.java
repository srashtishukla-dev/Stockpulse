package com.stockpulse.inventory;

import jakarta.persistence.LockModeType;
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

    @Query(value = """
            select p from Product p
            where (:search is null
                or lower(p.name) like lower(concat('%', :search, '%'))
                or lower(p.sku) like lower(concat('%', :search, '%')))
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
                or lower(p.name) like lower(concat('%', :search, '%'))
                or lower(p.sku) like lower(concat('%', :search, '%')))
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
}
