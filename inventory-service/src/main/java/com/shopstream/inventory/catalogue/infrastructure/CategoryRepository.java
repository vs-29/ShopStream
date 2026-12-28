package com.shopstream.inventory.catalogue.infrastructure;

import com.shopstream.inventory.catalogue.domain.Category;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findAllByOrderBySortOrder();
}