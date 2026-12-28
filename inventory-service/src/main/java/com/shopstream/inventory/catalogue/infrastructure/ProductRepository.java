package com.shopstream.inventory.catalogue.infrastructure;

import com.shopstream.inventory.catalogue.domain.Product;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    Page<Product> findByHiddenFalseAndNameContainingIgnoreCase(String name,Pageable pageable);
}