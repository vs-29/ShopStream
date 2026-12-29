package com.shopstream.order.ordering;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Uses the API the way a real customer would: sign up, get a token, order. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class OrderApiTests {

    static final AtomicLong nextPhone = new AtomicLong(9000000000L);
    static final String MILK = "11111111-1111-1111-1111-111111111111";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mockMvc;

    // ---- login ----

    @Test
    void aCustomerCanSignUpAndLogIn() throws Exception {
        String email = newCustomerEmail();
        send("/api/auth/login", null, null, login(email.toUpperCase(), "password123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void aWrongPasswordGets401() throws Exception {
        send("/api/auth/login", null, null, login(newCustomerEmail(), "wrong-password"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theSameEmailCannotSignUpTwice() throws Exception {
        String email = newCustomerEmail();
        send("/api/auth/signup", null, null, signUp(email)).andExpect(status().isConflict());
    }

    @Test
    void nobodyCanSignUpAsAdmin() throws Exception {
        String asAdmin = signUp(UUID.randomUUID() + "@test.com").replace("{", "{\"role\":\"ADMIN\",");
        String answer = send("/api/auth/signup", null, null, asAdmin).andReturn().getResponse().getContentAsString();
        assertEquals(false, answer.contains("ADMIN"));
    }

    // ---- orders ----

    @Test
    void orderingWithoutATokenGets401() throws Exception {
        send("/api/orders", null, "key-1", order(2)).andExpect(status().isUnauthorized());
    }

    @Test
    void aCustomerPlacesAnOrderAndSeesIt() throws Exception {
        String token = newCustomer();
        send("/api/orders", token, "key-1", order(2))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.total").value(6000));

        read("/api/orders/mine", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].items[0].name").value("Milk"));
    }

    @Test
    void moreThanFiveOfOneProductGets400() throws Exception {
        send("/api/orders", newCustomer(), "key-1", order(6)).andExpect(status().isBadRequest());
    }

    @Test
    void aCustomerCannotOpenSomeoneElsesOrder() throws Exception {
        String id = orderId(send("/api/orders", newCustomer(), "key-1", order(1)));
        read("/api/orders/" + id, newCustomer()).andExpect(status().isForbidden());
    }

    @Test
    void anAdminCanOpenAnyOrderButCannotPlaceOne() throws Exception {
        String admin = token(send("/api/auth/login", null, null, login("admin@test.com", "admin-password")));
        String id = orderId(send("/api/orders", newCustomer(), "key-1", order(1)));
        read("/api/orders/" + id, admin).andExpect(status().isOk());
        send("/api/orders", admin, "key-1", order(1)).andExpect(status().isForbidden());
    }

    @Test
    void onlyAnAdminCanPackAndOnlyAConfirmedOrder() throws Exception {
        String admin = token(send("/api/auth/login", null, null, login("admin@test.com", "admin-password")));
        String customer = newCustomer();
        String id = orderId(send("/api/orders", customer, "key-1", order(1)));

        send("/api/orders/" + id + "/packing", customer, null, "").andExpect(status().isForbidden());
        // it is not paid yet, so it cannot skip to PACKING
        send("/api/orders/" + id + "/packing", admin, null, "").andExpect(status().isConflict());
        send("/api/orders/" + UUID.randomUUID() + "/packing", admin, null, "").andExpect(status().isNotFound());
    }

    @Test
    void twoCustomersMayUseTheSameKey() throws Exception {
        String first = orderId(send("/api/orders", newCustomer(), "same-key", order(2)));
        String second = orderId(send("/api/orders", newCustomer(), "same-key", order(2)));
        assertEquals(false, first.equals(second));
    }

    // ---- YOUR TURN: delete the @Disabled lines once OrderService.place handles repeats ----

    @Test
    void theSameTapTwiceCreatesOneOrder() throws Exception {
        String token = newCustomer();
        String first = orderId(send("/api/orders", token, "same-key", order(2)));
        String second = orderId(send("/api/orders", token, "same-key", order(2)));
        assertEquals(first, second);
        read("/api/orders/mine", token).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void theSameKeyWithADifferentOrderGets422() throws Exception {
        String token = newCustomer();
        send("/api/orders", token, "same-key", order(2)).andExpect(status().isAccepted());
        send("/api/orders", token, "same-key", order(3)).andExpect(status().is(422));
    }

    @Test
    void tenTapsAtTheSameMomentCreateOneOrder() throws Exception {
        String token = newCustomer();
        Callable<Integer> tap = () -> send("/api/orders", token, "same-key", order(2))
                .andReturn().getResponse().getStatus();
        List<Integer> answers = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(10)) {
            for (var answer : threads.invokeAll(Collections.nCopies(10, tap))) {
                answers.add(answer.get());
            }
        }
        // each tap gets the order (202) or "clash, try again" (409), and only one order exists
        assertEquals(List.of(), answers.stream().filter(a -> a != 202 && a != 409).toList());
        read("/api/orders/mine", token).andExpect(jsonPath("$", hasSize(1)));
    }

    // ---- helpers ----

    private ResultActions send(String path, String token, String key, String body) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private ResultActions read(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    private String newCustomerEmail() throws Exception {
        String email = UUID.randomUUID() + "@test.com";
        send("/api/auth/signup", null, null, signUp(email)).andExpect(status().isCreated());
        return email;
    }

    private String newCustomer() throws Exception {
        return token(send("/api/auth/login", null, null, login(newCustomerEmail(), "password123")));
    }

    private String token(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.token");
    }

    private String orderId(ResultActions answer) throws Exception {
        return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String signUp(String email) {
        return """
                {"name":"Asha","email":"%s","phone":"%d","password":"password123"}
                """.formatted(email, nextPhone.incrementAndGet());
    }

    private String login(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private String order(int quantity) {
        return """
                {"deliveryAddress":"MG Road, Pune",
                 "lines":[{"productId":"%s","name":"Milk","quantity":%d,"unitPrice":3000}]}
                """.formatted(MILK, quantity);
    }
}
