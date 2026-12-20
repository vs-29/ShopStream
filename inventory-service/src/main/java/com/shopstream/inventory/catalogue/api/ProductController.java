package com.shopstream.inventory.catalogue.api;

import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductController {

    private final ProductRepository products;

    public ProductController(ProductRepository products) {
        this.products = products;
    }

    @GetMapping("/api/products")
    public List<ProductResponse> list() {
        return products.findByHiddenFalseOrderByName().stream()
                .map(p -> new ProductResponse(p.getId(), p.getName(), p.getUnitSize(), p.getPrice()))
                .toList();
    }

    public record ProductResponse(UUID id, String name, String unitSize, long price) {
    }
}