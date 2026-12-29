package com.shopstream.inventory.stock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.shopstream.events.EventEnvelope;
import com.shopstream.events.OrderCancelled;
import com.shopstream.events.OrderPlaced;
import com.shopstream.events.StockRejected;
import com.shopstream.events.StockReserved;
import com.shopstream.inventory.catalogue.application.ProductService;
import com.shopstream.inventory.messaging.OrderEventsListener;
import com.shopstream.inventory.messaging.OrderPlacedHandler;
import com.shopstream.inventory.messaging.OutboxEvent;
import com.shopstream.inventory.messaging.OutboxRepository;
import com.shopstream.inventory.stock.application.StockService;
import com.shopstream.inventory.stock.domain.StockReservation;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StockReservationRepository;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A real PostgreSQL, but no Kafka: each test hands the message to the listener itself, as Kafka would. */
@SpringBootTest
@Testcontainers
class ReservationTests {

    static final long STORE = 1L;
    static final long PRICE = 3000;
    static final Instant PAY_BEFORE = Instant.parse("2026-12-29T10:02:00Z");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    OrderEventsListener listener;

    @Autowired
    ProductService productService;

    @Autowired
    StockService stockService;

    @Autowired
    StoreStockRepository stocks;

    @Autowired
    StockReservationRepository reservations;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    JsonMapper json;

    @Autowired
    PlatformTransactionManager transactions;

    // the real handler, but a test can make something happen right after it
    @MockitoSpyBean
    OrderPlacedHandler handler;

    @Test
    void aChangedPriceIsRejectedAndNothingIsTaken() {
        UUID milk = product(10);
        UUID orderId = UUID.randomUUID();

        listener.onEvent(orderPlaced(orderId, new OrderPlaced.Line(milk, 2, PRICE - 500)));

        StockRejected answer = rejected(orderId);
        assertEquals(StockRejected.Reason.PRICE_CHANGED, answer.reason());
        assertEquals(PRICE, answer.currentPrice());
        assertEquals(10, left(milk));
        assertTrue(reservations.findByOrderId(orderId).isEmpty());
    }

    @Test
    void whenEverythingIsThereAllItemsAreReserved() {
        UUID milk = product(10);
        UUID bread = product(4);
        UUID orderId = UUID.randomUUID();

        listener.onEvent(orderPlaced(orderId, line(milk, 2), line(bread, 4)));

        assertEquals(8, left(milk));
        assertEquals(0, left(bread));
        assertTrue(reservations.findByOrderId(orderId).isPresent());
        assertEquals(StockReserved.TYPE, answer(orderId).eventType());
    }

    @Test
    void ifOneItemIsShortNothingIsTaken() {
        UUID milk = product(10);
        UUID bread = product(1);
        UUID orderId = UUID.randomUUID();

        listener.onEvent(orderPlaced(orderId, line(milk, 2), line(bread, 3)));

        StockRejected answer = rejected(orderId);
        assertEquals(StockRejected.Reason.OUT_OF_STOCK, answer.reason());
        assertEquals(bread, answer.productId());
        assertEquals(1, answer.available());
        assertEquals(10, left(milk)); // all or none: the milk stays on the shelf too
        assertTrue(reservations.findByOrderId(orderId).isEmpty());
    }

    @Test
    void aProductWeDoNotSellIsRejected() {
        UUID hidden = product(10);
        productService.hide(hidden);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        listener.onEvent(orderPlaced(first, line(hidden, 1)));
        listener.onEvent(orderPlaced(second, line(UUID.randomUUID(), 1)));

        assertEquals(StockRejected.Reason.OUT_OF_STOCK, rejected(first).reason());
        assertEquals(StockRejected.Reason.OUT_OF_STOCK, rejected(second).reason());
        assertEquals(10, left(hidden));
    }

    /** 100 orders want 1 each, and we have 10. Ten threads work at once, so they really do get in each other's way. */
    @Test
    void aHundredOrdersForTheLastTenNeverOversell() throws Exception {
        UUID milk = product(10);
        List<UUID> orderIds = new ArrayList<>();
        List<Callable<Void>> work = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            UUID orderId = UUID.randomUUID();
            String message = orderPlaced(orderId, line(milk, 1));
            orderIds.add(orderId);
            work.add(() -> {
                deliverLikeKafka(message);
                return null;
            });
        }

        try (var threads = Executors.newFixedThreadPool(10)) {
            for (Future<Void> done : threads.invokeAll(work)) {
                done.get(); // throws if that order failed
            }
        }

        assertEquals(0, left(milk));
        assertEquals(10, orderIds.stream().filter(id -> reservations.findByOrderId(id).isPresent()).count());
        assertEquals(90, orderIds.stream().filter(id -> answer(id).eventType().equals(StockRejected.TYPE)).count());
    }

    @Test
    void whenSomeoneElseChangesTheStockFirstWeTryAgainWithFreshStock() {
        UUID milk = product(10);
        UUID orderId = UUID.randomUUID();
        someoneElseTakesOneMilk(milk, 1); // only during our first try

        listener.onEvent(orderPlaced(orderId, line(milk, 2)));

        verify(handler, times(2)).handle(any());
        assertEquals(7, left(milk)); // 10, minus 1 for them, minus 2 for us. Nobody's change is lost.
        assertEquals(StockReserved.TYPE, answer(orderId).eventType());
    }

    @Test
    void afterThreeTriesWeGiveTheEventBackToKafkaAndDoNotSayOutOfStock() {
        UUID milk = product(10);
        UUID orderId = UUID.randomUUID();
        String message = orderPlaced(orderId, line(milk, 2));
        someoneElseTakesOneMilk(milk, 3); // during all three tries

        assertThrows(OptimisticLockingFailureException.class, () -> listener.onEvent(message));

        verify(handler, times(3)).handle(any());
        assertEquals(List.of(), answers(orderId));

        // Kafka brings the same event again. It must not look like a repeat.
        listener.onEvent(message);
        assertEquals(StockReserved.TYPE, answer(orderId).eventType());
        assertEquals(5, left(milk));
    }

    @Test
    void cancellingAnOrderThatReservedNothingChangesNothing() {
        UUID milk = product(1);
        UUID orderId = UUID.randomUUID();
        listener.onEvent(orderPlaced(orderId, line(milk, 2)));

        listener.onEvent(orderCancelled(orderId, "OUT_OF_STOCK"));

        assertEquals(1, left(milk));
    }

    // ---- putting stock back (P5) ----

    @Test
    void whenThePaymentFailsTheItemsGoBackOnTheShelf() {
        UUID milk = product(10);
        UUID bread = product(4);
        UUID orderId = UUID.randomUUID();
        listener.onEvent(orderPlaced(orderId, line(milk, 2), line(bread, 4)));

        listener.onEvent(orderCancelled(orderId, "PAYMENT_FAILED"));

        assertEquals(10, left(milk));
        assertEquals(4, left(bread));
        assertEquals(StockReservation.Status.RELEASED, reservations.findByOrderId(orderId).orElseThrow().getStatus());
    }

    @Test
    void twoCancelEventsForOneOrderPutTheItemsBackOnce() {
        UUID milk = product(10);
        UUID orderId = UUID.randomUUID();
        listener.onEvent(orderPlaced(orderId, line(milk, 2)));

        // two different events, so processed_events does not stop the second one
        listener.onEvent(orderCancelled(orderId, "PAYMENT_FAILED"));
        listener.onEvent(orderCancelled(orderId, "PAYMENT_FAILED"));

        assertEquals(10, left(milk)); // and not 12
    }

    @Test
    void puttingBackAlsoTriesAgainWhenSomeoneElseChangesTheStock() throws Exception {
        UUID milk = product(100);
        List<String> cancels = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            UUID orderId = UUID.randomUUID();
            listener.onEvent(orderPlaced(orderId, line(milk, 2)));
            cancels.add(orderCancelled(orderId, "PAYMENT_FAILED"));
        }
        assertEquals(60, left(milk));

        try (var threads = Executors.newFixedThreadPool(5)) {
            List<Callable<Void>> work = new ArrayList<>();
            for (String message : cancels) {
                work.add(() -> {
                    deliverLikeKafka(message);
                    return null;
                });
            }
            for (Future<Void> done : threads.invokeAll(work)) {
                done.get();
            }
        }

        assertEquals(100, left(milk));
    }

    /** Inventory was down for more than 2 minutes, so both events waited in Kafka and arrive right after each other. */
    @Test
    void anOrderThatTimedOutBeforeWeSawItLeavesNoStockReserved() {
        UUID milk = product(10);
        UUID orderId = UUID.randomUUID();

        listener.onEvent(orderPlaced(orderId, line(milk, 2)));
        listener.onEvent(orderCancelled(orderId, OrderCancelled.TIMEOUT));

        assertEquals(10, left(milk));
        // Payment may still hear "reserved", so that event must carry the time limit
        assertEquals(PAY_BEFORE, json.treeToValue(answer(orderId).payload(), StockReserved.class).payBefore());
    }

    // ---- helpers ----

    /** After our handler has read the stock, and before we save, another transaction takes 1. */
    private void someoneElseTakesOneMilk(UUID milk, int howManyTimes) {
        var otherTransaction = new TransactionTemplate(transactions);
        otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var turns = new AtomicInteger();
        doAnswer(call -> {
            Object result = call.callRealMethod();
            if (turns.incrementAndGet() <= howManyTimes) {
                otherTransaction.executeWithoutResult(t -> stockService.adjust(STORE, milk, -1, "someone else"));
            }
            return result;
        }).when(handler).handle(any());
    }

    /** Kafka brings a failed message again, so an order that lost 3 times gets another chance. */
    private void deliverLikeKafka(String message) {
        for (int delivery = 1; delivery <= 100; delivery++) {
            try {
                listener.onEvent(message);
                return;
            } catch (OptimisticLockingFailureException e) {
                // another order was faster, deliver it again
            }
        }
        throw new IllegalStateException("Still losing after 100 deliveries");
    }

    private UUID product(int inStock) {
        UUID id = productService.add("SKU-" + UUID.randomUUID(), "Test product", 2L, "1 piece", PRICE, null).getId();
        stockService.adjust(STORE, id, inStock, "delivery");
        return id;
    }

    private int left(UUID productId) {
        return stocks.findById(new StoreStock.Key(STORE, productId)).orElseThrow().getAvailableQty();
    }

    private OrderPlaced.Line line(UUID productId, int qty) {
        return new OrderPlaced.Line(productId, qty, PRICE);
    }

    private String orderPlaced(UUID orderId, OrderPlaced.Line... lines) {
        long total = Arrays.stream(lines).mapToLong(l -> l.qty() * l.unitPrice()).sum();
        var order = new OrderPlaced(orderId, UUID.randomUUID(), STORE, List.of(lines), total, PAY_BEFORE);
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), OrderPlaced.TYPE, 1,
                Instant.now(), "test", orderId, order));
    }

    private String orderCancelled(UUID orderId, String reason) {
        return json.writeValueAsString(new EventEnvelope<>(UUID.randomUUID(), OrderCancelled.TYPE, 1,
                Instant.now(), "test", orderId, new OrderCancelled(orderId, reason, "PLACED", 6000L)));
    }

    private List<EventEnvelope<JsonNode>> answers(UUID orderId) {
        return outbox.findAll().stream()
                .filter(e -> e.getAggregateId().equals(orderId))
                .map(OutboxEvent::getPayload)
                .map(p -> json.<EventEnvelope<JsonNode>>readValue(p, new TypeReference<>() { }))
                .toList();
    }

    /** The one event Inventory wants to send about this order. */
    private EventEnvelope<JsonNode> answer(UUID orderId) {
        List<EventEnvelope<JsonNode>> all = answers(orderId);
        assertEquals(1, all.size());
        return all.getFirst();
    }

    private StockRejected rejected(UUID orderId) {
        EventEnvelope<JsonNode> answer = answer(orderId);
        assertEquals(StockRejected.TYPE, answer.eventType());
        return json.treeToValue(answer.payload(), StockRejected.class);
    }
}
