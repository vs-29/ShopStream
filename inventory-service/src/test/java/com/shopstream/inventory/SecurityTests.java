package com.shopstream.inventory;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SecurityTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mockMvc;

    static final String JUICE = """
            {"sku":"SEC-1","name":"Juice","categoryId":4,"unitSize":"1 l","price":9900}
            """;

    @Test
    void anyoneCanReadTheCatalogue() throws Exception {
        mockMvc.perform(get("/api/products")).andExpect(status().isOk());
    }

    @Test
    void addingAProductWithoutATokenGets401() throws Exception {
        mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(JUICE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aCustomerCannotAddProductsOrChangeStock() throws Exception {
        mockMvc.perform(post("/api/products").with(user("customer").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content(JUICE))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/stock/adjust").with(user("customer").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAdminCanAddProducts() throws Exception {
        mockMvc.perform(post("/api/products").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(JUICE))
                .andExpect(status().isCreated());
    }
}
