package com.shopstream.inventory.stock.api;

import com.shopstream.inventory.stock.application.StockService;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StockController {

    private final StoreStockRepository stocks;
    private final StockService stockService;

    public StockController(StoreStockRepository stocks, StockService stockService) {
        this.stocks = stocks;
        this.stockService = stockService;
    }

    @GetMapping("/api/stock")
    public List<StockResponse> list(@RequestParam Long storeId) {
        return stocks.findByStoreId(storeId).stream().map(this::toResponse).toList();
    }

    @GetMapping("/api/stock/low")
    public List<StockResponse> low(@RequestParam Long storeId) {
        return stocks.findLowStock(storeId).stream().map(this::toResponse).toList();
    }

    @PostMapping("/api/stock/adjust")
    public StockResponse adjust(@Valid @RequestBody AdjustStockRequest request) {
        return toResponse(stockService.adjust(request.storeId(), request.productId(),
                request.amount(), request.reason()));
    }

    private StockResponse toResponse(StoreStock s) {
        return new StockResponse(s.getStoreId(), s.getProductId(), s.getAvailableQty());
    }

    public record AdjustStockRequest(
            @NotNull Long storeId,
            @NotNull UUID productId,
            int amount,
            @NotBlank String reason) {
    }

    public record StockResponse(Long storeId, UUID productId, int availableQty) {
    }
}