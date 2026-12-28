package com.shopstream.inventory.stock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.shopstream.inventory.catalogue.application.ProductService;
import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.stock.application.StockService;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers
class StockServiceTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    ProductService productService;

    @Autowired
    StockService stockService;

    @Autowired
    StoreStockRepository stocks;

    @Test
    void stockNeverGoesBelowZero() {
        // Arrange: a product with 3 in stock
        Product milk = productService.add("TEST-MILK", "Milk", 2L, "500 ml", 3000, null);
        stockService.adjust(1L, milk.getId(), 3, "delivery");

        // Act and assert: taking 5 must be refused
        assertThrows(ResponseStatusException.class,
                () -> stockService.adjust(1L, milk.getId(), -5, "too many"));

        // Assert: the stock is still 3
        StoreStock stock = stocks.findById(new StoreStock.Key(1L, milk.getId())).orElseThrow();
        assertEquals(3, stock.getAvailableQty());
    }
}