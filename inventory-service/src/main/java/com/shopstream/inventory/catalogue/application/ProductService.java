package com.shopstream.inventory.catalogue.application;

import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProductService {

    private final ProductRepository products;

    public ProductService(ProductRepository products) {
        this.products = products;
    }

    @Transactional
    public Product add(String sku, String name, Long categoryId,
                       String unitSize, long price, String imageUrl) {
        Product product = new Product(sku, name, categoryId, unitSize, price, imageUrl, Instant.now());
        return products.save(product);
    }

    @Transactional
    public void hide(UUID id) {
        Product product = products.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        product.hide();
    }

    @Transactional
    public Product edit(UUID id, String name, Long categoryId, String unitSize, long price, String imageUrl) {
        Product product = products.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        product.edit(name, categoryId, unitSize, price, imageUrl);
        return product;
    }
}