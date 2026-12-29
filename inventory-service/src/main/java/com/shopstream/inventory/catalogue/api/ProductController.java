package com.shopstream.inventory.catalogue.api;

import com.shopstream.inventory.catalogue.application.ProductService;
import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@RestController
public class ProductController {

    // Release 1 has one store
    private static final Long MAIN_STORE = 1L;

    private final ProductRepository products;
    private final StoreStockRepository stocks;
    private final ProductService productService;

    public ProductController(ProductRepository products, StoreStockRepository stocks, ProductService productService) {
        this.products = products;
        this.stocks = stocks;
        this.productService = productService;
    }

    @GetMapping("/api/products")
    public ProductPage list(@RequestParam(defaultValue = "") String search,
                            @RequestParam(required = false) Long categoryId,
                            @RequestParam(required = false) Long minPrice,
                            @RequestParam(required = false) Long maxPrice,
                            @RequestParam(defaultValue = "name") String sort,
                            @RequestParam(defaultValue = "0") int page) {
        Sort order = switch (sort) {
            case "price" -> Sort.by("price");
            case "price_desc" -> Sort.by("price").descending();
            case "newest" -> Sort.by("createdAt").descending();
            default -> Sort.by("name");
        };
        Page<Product> result = products.search(search, categoryId, minPrice, maxPrice,
                // the id decides between equal names or prices, so no product is on two pages or on none
                PageRequest.of(page, 20, order.and(Sort.by("id"))));
        // one query for the stock of the whole page, not one per product
        List<UUID> ids = result.getContent().stream().map(Product::getId).toList();
        Map<UUID, Integer> stock = stocks.findByStoreIdAndProductIdInOrderByProductId(MAIN_STORE, ids).stream()
                .collect(Collectors.toMap(StoreStock::getProductId, StoreStock::getAvailableQty));
        List<ListedProduct> items = result.getContent().stream()
                .map(p -> new ListedProduct(p.getId(), p.getName(), p.getUnitSize(), p.getPrice(),
                        stock.getOrDefault(p.getId(), 0))) // never stocked means none
                .toList();
        return new ProductPage(items, page, result.getTotalPages(), result.getTotalElements());
    }

    public record ProductPage(List<ListedProduct> items, int page, int totalPages, long totalItems) {
    }

    /** availableQty is the stock of this moment. Only the reservation decides for sure, see ReservationService. */
    public record ListedProduct(UUID id, String name, String unitSize, long price, int availableQty) {
    }

    @PostMapping("/api/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse add(@Valid  @RequestBody NewProductRequest request) {
        Product p = productService.add(request.sku(), request.name(), request.categoryId(),
                request.unitSize(), request.price(), request.imageUrl());
        return new ProductResponse(p.getId(), p.getName(), p.getUnitSize(), p.getPrice());
    }

    @PostMapping("/api/products/{id}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@PathVariable UUID id) {
        productService.hide(id);
    }

    @PutMapping("/api/products/{id}")
    public ProductResponse edit(@PathVariable UUID id, @Valid @RequestBody EditProductRequest request) {
        Product p = productService.edit(id, request.name(), request.categoryId(),
                request.unitSize(), request.price(), request.imageUrl());
        return new ProductResponse(p.getId(), p.getName(), p.getUnitSize(), p.getPrice());
    }

    public record EditProductRequest(
            @NotBlank String name,
            @NotNull Long categoryId,
            @NotBlank String unitSize,
            @Positive long price,
            String imageUrl) {
    }
    public record NewProductRequest(
            @NotBlank String sku,
            @NotBlank String name,
            @NotNull Long categoryId,
            @NotBlank String unitSize,
            @Positive long price,
            String imageUrl) {
    }

    public record ProductResponse(UUID id, String name, String unitSize, long price) {
    }
}