package com.shopstream.order.ordering;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jayway.jsonpath.JsonPath;
import com.shopstream.events.DeliveryPickedUp;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.order.ordering.application.OrderService;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts a real web server and listens to /api/orders/stream the way a browser does. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class LiveOrdersTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @LocalServerPort
    int port;

    @Autowired
    OrderService orders;

    final HttpClient browser = HttpClient.newHttpClient();

    @Test
    void aCustomerHearsAboutTheirOwnOrderAndNobodyElses() throws Exception {
        String asha = newCustomer();
        String ravi = newCustomer();
        try (Line ashasLine = listen(asha); Line ravisLine = listen(ravi); Line adminsLine = listen(admin())) {
            UUID ashasOrder = placeOrder(asha);
            UUID ravisOrder = placeOrder(ravi);

            ashasLine.waitFor(ashasOrder, "PLACED", 0);
            ravisLine.waitFor(ravisOrder, "PLACED", 0);
            adminsLine.waitFor(ashasOrder, "PLACED", 0);
            adminsLine.waitFor(ravisOrder, "PLACED", 0);
            assertFalse(ashasLine.heardAbout(ravisOrder));
            assertFalse(ravisLine.heardAbout(ashasOrder));
        }
    }

    @Test
    void everyChangeArrivesWithAHigherVersion() throws Exception {
        String asha = newCustomer();
        try (Line line = listen(asha)) {
            UUID paid = placeOrder(asha);
            UUID declined = placeOrder(asha);
            orders.paymentCompleted(new PaymentCompleted(paid, UUID.randomUUID(), 6000));
            orders.paymentFailed(new PaymentFailed(declined, PaymentFailed.Reason.DECLINED));

            line.waitFor(paid, "CONFIRMED", 1);
            line.waitFor(declined, "CANCELLED", 1);
            assertTrue(line.heard.stream().anyMatch(m -> m.contains("\"cancelReason\":\"PAYMENT_FAILED\"")));
        }
    }

    @Test
    void onlyTheCustomerSeesTheCodeAndOnlyWhileTheRiderIsOnTheWay() throws Exception {
        String asha = newCustomer();
        try (Line ashasLine = listen(asha); Line adminsLine = listen(admin())) {
            UUID order = placeOrder(asha);
            orders.paymentCompleted(new PaymentCompleted(order, UUID.randomUUID(), 6000));
            orders.startPacking(order);
            orders.markPacked(order);
            assertNull(otp(get("/api/orders/" + order, asha)));

            orders.pickedUp(new DeliveryPickedUp(order, UUID.randomUUID(), Instant.now()));
            ashasLine.waitFor(order, "OUT_FOR_DELIVERY", 4);
            adminsLine.waitFor(order, "OUT_FOR_DELIVERY", 4);

            String otp = otp(get("/api/orders/" + order, asha));
            assertTrue(otp.matches("[0-9]{4}"));
            assertNull(otp(get("/api/orders/" + order, admin())));
            String field = "\"deliveryOtp\":\"";
            assertTrue(ashasLine.heard.stream().anyMatch(m -> m.contains(field + otp)));
            assertFalse(adminsLine.heard.stream().anyMatch(m -> m.contains(field)));
            assertFalse(get("/api/orders", admin()).body().contains(field));
        }
    }

    @Test
    void theLineNeedsALogin() throws Exception {
        assertEquals(401, get("/api/orders/stream", "not-a-token").statusCode());
    }

    @Test
    void onlyAnAdminMayListEveryonesOrders() throws Exception {
        String asha = newCustomer();
        UUID order = placeOrder(asha);

        HttpResponse<String> list = get("/api/orders", admin());
        assertEquals(200, list.statusCode());
        assertTrue(list.body().contains(order.toString()));
        assertTrue(list.body().contains("Milk"));
        assertEquals(403, get("/api/orders", asha).statusCode());
    }

    // ---- helpers ----

    /** An open line, and everything that was said on it so far. */
    record Line(List<String> heard, Stream<String> lines) implements AutoCloseable {

        void waitFor(UUID orderId, String status, int version) {
            await().atMost(Duration.ofSeconds(5)).until(() -> heard.stream().anyMatch(m ->
                    m.contains(orderId.toString())
                            && m.contains("\"status\":\"" + status + "\"")
                            && m.contains("\"version\":" + version)));
        }

        boolean heardAbout(UUID orderId) {
            return heard.stream().anyMatch(m -> m.contains(orderId.toString()));
        }

        @Override
        public void close() {
            lines.close();
        }
    }

    private Line listen(String token) throws Exception {
        Stream<String> lines = browser.send(request("/api/orders/stream", token).build(), BodyHandlers.ofLines()).body();
        Line line = new Line(new CopyOnWriteArrayList<>(), lines);
        Thread.ofVirtual().start(() -> {
            try {
                lines.forEach(line.heard::add);
            } catch (RuntimeException e) {
                // the test closed the line
            }
        });
        await().atMost(Duration.ofSeconds(5)).until(() -> line.heard.contains("event:connected"));
        return line;
    }

    private String otp(HttpResponse<String> order) {
        return JsonPath.read(order.body(), "$.deliveryOtp");
    }

    private UUID placeOrder(String token) throws Exception {
        String body = """
                {"deliveryAddress":"MG Road, Pune",
                 "lines":[{"productId":"%s","name":"Milk","quantity":2,"unitPrice":3000}]}
                """.formatted(UUID.randomUUID());
        String answer = post("/api/orders", request("/api/orders", token)
                .header("Idempotency-Key", UUID.randomUUID().toString()), body);
        return UUID.fromString(JsonPath.read(answer, "$.id"));
    }

    private String newCustomer() throws Exception {
        String phone = "9" + String.format("%09d", Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000));
        return JsonPath.read(post("/api/auth/signup", request("/api/auth/signup", null), """
                {"name":"Asha","email":"%s@test.com","phone":"%s","password":"password123"}
                """.formatted(UUID.randomUUID(), phone)), "$.token");
    }

    private String admin() throws Exception {
        return JsonPath.read(post("/api/auth/login", request("/api/auth/login", null), """
                {"email":"admin@test.com","password":"admin-password"}
                """), "$.token");
    }

    private HttpResponse<String> get(String path, String token) throws IOException, InterruptedException {
        return browser.send(request(path, token).build(), BodyHandlers.ofString());
    }

    private String post(String path, HttpRequest.Builder request, String body) throws Exception {
        return browser.send(request.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), BodyHandlers.ofString()).body();
    }

    private HttpRequest.Builder request(String path, String token) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }
}
