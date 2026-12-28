package com.shopstream.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.PaymentCompleted;
import com.shopstream.events.PaymentFailed;
import com.shopstream.events.StockReserved;
import com.shopstream.payment.gateway.GatewayException;
import com.shopstream.payment.gateway.PaymentGateway.ChargeResult;
import com.shopstream.payment.gateway.SimulatedGateway;
import com.shopstream.payment.messaging.InventoryEventsListener;
import com.shopstream.payment.messaging.OutboxEvent;
import com.shopstream.payment.messaging.OutboxRepository;
import com.shopstream.payment.payments.application.VoidService;
import com.shopstream.payment.payments.domain.PaymentStatus;
import com.shopstream.payment.payments.infrastructure.PaymentRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A real PostgreSQL, but no Kafka. Mockito plays the gateway, so each test decides how it answers. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PaymentTests {

    static final long TOTAL = 6000;
    static final ChargeResult APPROVED = new ChargeResult(true, "REF-1");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    InventoryEventsListener listener;

    @Autowired
    VoidService voids;

    @Autowired
    PaymentRepository payments;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    CircuitBreaker breaker;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    JsonMapper json;

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    SimulatedGateway gateway;

    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void startFresh() {
        breaker.reset();
        payments.deleteAllInBatch();
    }

    @Test
    void anApprovedPaymentIsSavedAndPublished() {
        when(gateway.charge(any(), eq(TOTAL))).thenReturn(APPROVED);

        listener.onEvent(stockReserved(orderId));

        assertEquals(PaymentStatus.CAPTURED, statusOf(orderId));
        assertEquals(PaymentCompleted.TYPE, answer(orderId).eventType());
    }

    @Test
    void aDeclinedPaymentIsNotTriedAgain() {
        when(gateway.charge(any(), anyLong())).thenReturn(new ChargeResult(false, "REF-2"));

        listener.onEvent(stockReserved(orderId));

        verify(gateway, times(1)).charge(any(), anyLong());
        assertEquals(PaymentStatus.FAILED, statusOf(orderId));
        assertEquals(PaymentFailed.Reason.DECLINED, failureOf(orderId));
    }

    @Test
    void theSameEventTwiceIsPaidOnce() {
        when(gateway.charge(any(), anyLong())).thenReturn(APPROVED);
        String message = stockReserved(orderId);

        listener.onEvent(message);
        listener.onEvent(message);

        verify(gateway, times(1)).charge(any(), anyLong());
        assertEquals(PaymentCompleted.TYPE, answer(orderId).eventType());
    }

    @Test
    void ifTheFirstAnswerIsTooLateTheSecondTryUsesTheSameKey() {
        when(gateway.charge(any(), anyLong())).thenAnswer(call -> {
            Thread.sleep(1000); // the tests wait only 300 ms
            return APPROVED;
        }).thenReturn(APPROVED);

        listener.onEvent(stockReserved(orderId));

        assertEquals(2, keysSentToTheGateway().size());
        assertEquals(1, keysSentToTheGateway().stream().distinct().count());
        assertEquals(PaymentStatus.CAPTURED, statusOf(orderId));
    }

    @Test
    void withoutAnyAnswerTheOrderFailsAndTheChargeIsCancelledLater() {
        when(gateway.charge(any(), anyLong())).thenThrow(new GatewayException("down"));
        doThrow(new GatewayException("still down")).doNothing().when(gateway).cancel(orderId);

        listener.onEvent(stockReserved(orderId));

        verify(gateway, times(3)).charge(any(), anyLong());
        assertEquals(PaymentFailed.Reason.GATEWAY_UNAVAILABLE, failureOf(orderId));

        voids.cancelUnclearPayments();
        assertEquals(PaymentStatus.VOIDING, statusOf(orderId)); // the gateway is still down, so we keep trying
        voids.cancelUnclearPayments();
        assertEquals(PaymentStatus.VOIDED, statusOf(orderId));
    }

    @Test
    void whenTheGatewayKeepsFailingTheBreakerStopsCallingIt() {
        when(gateway.charge(any(), anyLong())).thenThrow(new GatewayException("down"));
        for (int i = 0; i < 2; i++) {
            listener.onEvent(stockReserved(UUID.randomUUID()));
        }
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        int callsSoFar = keysSentToTheGateway().size();

        listener.onEvent(stockReserved(orderId));

        assertEquals(callsSoFar, keysSentToTheGateway().size()); // not called again
        assertEquals(PaymentFailed.Reason.GATEWAY_UNAVAILABLE, failureOf(orderId));
    }

    @Test
    void onlyAnAdminCanLookAtAPayment() throws Exception {
        when(gateway.charge(any(), anyLong())).thenReturn(APPROVED);
        listener.onEvent(stockReserved(orderId));
        String path = "/api/payments/" + orderId;

        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mockMvc.perform(get(path).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTURED"));
        mockMvc.perform(get("/api/payments/" + UUID.randomUUID()).with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    // ---- YOUR TURN: delete these two @Disabled lines when P5 part 1 is done ----

    @Test
    void twoDifferentEventsAboutOneOrderChargeItOnce() {
        when(gateway.charge(any(), anyLong())).thenReturn(APPROVED);

        // the event ids are different, so processed_events does not stop the second one
        listener.onEvent(stockReserved(orderId));
        listener.onEvent(stockReserved(orderId));

        verify(gateway, times(1)).charge(any(), anyLong());
        assertEquals(PaymentCompleted.TYPE, answer(orderId).eventType());
    }

    @Test
    void afterACrashTheGatewaySeesTheSameKeyAgain() {
        when(gateway.charge(any(), anyLong())).thenReturn(APPROVED);
        String message = stockReserved(orderId);

        // the gateway took the money, and then we crash before anything is saved
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(t -> {
            listener.onEvent(message);
            throw new IllegalStateException("crash");
        }));
        listener.onEvent(message); // Kafka brings the event again

        assertEquals(List.of(orderId, orderId), keysSentToTheGateway());
        assertEquals(PaymentStatus.CAPTURED, statusOf(orderId));
    }

    // ---- helpers ----

    private List<UUID> keysSentToTheGateway() {
        return mockingDetails(gateway).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("charge"))
                .map(call -> call.<UUID>getArgument(0))
                .toList();
    }

    private String stockReserved(UUID order) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), StockReserved.TYPE, 1, Instant.now(),
                "test", order, new StockReserved(order, UUID.randomUUID(), TOTAL)));
    }

    private PaymentStatus statusOf(UUID order) {
        return payments.findByOrderId(order).orElseThrow().getStatus();
    }

    /** The one event Payment wants to send about this order. */
    private EventEnvelope<JsonNode> answer(UUID order) {
        List<String> all = outbox.findAll().stream()
                .filter(e -> e.getAggregateId().equals(order))
                .map(OutboxEvent::getPayload)
                .toList();
        assertEquals(1, all.size());
        return json.readValue(all.getFirst(), new TypeReference<>() { });
    }

    private PaymentFailed.Reason failureOf(UUID order) {
        EventEnvelope<JsonNode> answer = answer(order);
        assertEquals(PaymentFailed.TYPE, answer.eventType());
        return json.treeToValue(answer.payload(), PaymentFailed.class).reason();
    }
}
