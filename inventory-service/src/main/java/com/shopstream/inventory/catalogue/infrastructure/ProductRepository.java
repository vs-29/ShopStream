package com.shopstream.inventory.catalogue.infrastructure;

import com.shopstream.inventory.catalogue.domain.Product;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    List<Product> findByHiddenFalseAndNameContainingIgnoreCaseOrderByName(String name);
}