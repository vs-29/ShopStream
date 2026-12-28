package com.shopstream.inventory.catalogue.infrastructure;

import com.shopstream.inventory.catalogue.domain.Product;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    @Query("""
        select p from Product p
        where p.hidden = false
          and lower(p.name) like lower(concat('%', :search, '%'))
          and (:categoryId is null or p.categoryId = :categoryId)
          and (:minPrice is null or p.price >= :minPrice)
          and (:maxPrice is null or p.price <= :maxPrice)
        """)
    Page<Product> search(String search, Long categoryId, Long minPrice, Long maxPrice, Pageable pageable);
}