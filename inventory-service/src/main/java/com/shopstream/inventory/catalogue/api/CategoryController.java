package com.shopstream.inventory.catalogue.api;

import java.io.Serializable;
import org.springframework.cache.annotation.Cacheable;
import com.shopstream.inventory.catalogue.infrastructure.CategoryRepository;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CategoryController {

    private final CategoryRepository categories;

    public CategoryController(CategoryRepository categories) {
        this.categories = categories;
    }

    @Cacheable("categories")
    @GetMapping("/api/categories")
    public List<CategoryResponse> list() {
        return categories.findAllByOrderBySortOrder().stream()
                .map(c -> new CategoryResponse(c.getId(), c.getName()))
                .toList();
    }

    public record CategoryResponse(Long id, String name) implements Serializable {
    }
}