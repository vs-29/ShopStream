package com.shopstream.inventory.catalogue.api;

import com.shopstream.inventory.catalogue.application.ProductService;
import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductController {

    private final ProductRepository products;
    private final ProductService productService;

    public ProductController(ProductRepository products, ProductService productService) {
        this.products = products;
        this.productService = productService;
    }

    @GetMapping("/api/products")
    public List<ProductResponse> list() {
        return products.findByHiddenFalseOrderByName().stream()
                .map(p -> new ProductResponse(p.getId(), p.getName(), p.getUnitSize(), p.getPrice()))
                .toList();
    }

    @PostMapping("/api/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse add(@RequestBody NewProductRequest request) {
        Product p = productService.add(request.sku(), request.name(), request.categoryId(),
                request.unitSize(), request.price(), request.imageUrl());
        return new ProductResponse(p.getId(), p.getName(), p.getUnitSize(), p.getPrice());
    }

    public record NewProductRequest(String sku, String name, Long categoryId,
                                    String unitSize, long price, String imageUrl) {
    }

    public record ProductResponse(UUID id, String name, String unitSize, long price) {
    }
}