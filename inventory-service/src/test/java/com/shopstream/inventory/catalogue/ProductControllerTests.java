package com.shopstream.inventory.catalogue;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shopstream.inventory.catalogue.application.ProductService;
import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.stock.application.StockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ProductControllerTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ProductService productService;

    @Autowired
    StockService stockService;

    @Test
    @WithMockUser(roles = "ADMIN")
    void takingAwayMoreThanThereIsSaysHowManyAreLeft() throws Exception {
        Product rice = productService.add("LESS-1", "Rice", 3L, "1 kg", 8000, null);
        stockService.adjust(1L, rice.getId(), 3, "delivery");

        mockMvc.perform(post("/api/stock/adjust")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"storeId":1,"productId":"%s","amount":-5,"reason":"damaged"}
                                """.formatted(rice.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Not enough stock: only 3 left"));
    }

    @Test
    void theListSaysHowManyAreInStock() throws Exception {
        Product tea = productService.add("LIST-1", "Listed Tea", 4L, "100 g", 9000, null);
        productService.add("LIST-2", "Listed Water", 4L, "1 l", 2000, null); // never had any stock
        stockService.adjust(1L, tea.getId(), 7, "delivery");

        mockMvc.perform(get("/api/products").param("search", "Listed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].availableQty").value(7))
                .andExpect(jsonPath("$.items[1].availableQty").value(0));
    }

    @Test
    @WithMockUser(roles = "ADMIN") // only admins may add products
    void badProductGets400() throws Exception {
        // Arrange: a product with an empty name and a negative price
        String badProduct = """
                {"sku":"BAD-1","name":"","categoryId":2,"unitSize":"1 kg","price":-100}
                """;

        // Act: send it to the API
        var result = mockMvc.perform(post("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content(badProduct));

        // Assert: YOUR TURN
    }
}