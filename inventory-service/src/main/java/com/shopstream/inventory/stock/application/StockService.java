package com.shopstream.inventory.stock.application;

import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StockService {

    private static final Logger log = LoggerFactory.getLogger(StockService.class);

    private final StoreStockRepository stocks;
    private final ProductRepository products;

    public StockService(StoreStockRepository stocks, ProductRepository products) {
        this.stocks = stocks;
        this.products = products;
    }

    @Transactional
    public StoreStock adjust(Long storeId, UUID productId, int amount, String reason) {
        if (!products.existsById(productId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }

        StoreStock stock = stocks.findById(new StoreStock.Key(storeId, productId))
                .orElseGet(() -> new StoreStock(storeId, productId));

        if (stock.getAvailableQty() + amount < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Not enough stock: only " + stock.getAvailableQty() + " left");
        }

        stock.change(amount);
        log.info("Stock changed by {} for product {} in store {}: {}", amount, productId, storeId, reason);
        return stocks.save(stock);
    }
}