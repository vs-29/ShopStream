package com.shopstream.order.ordering.api;

import com.shopstream.order.ordering.application.OrderChanged;
import com.shopstream.order.ordering.domain.Order;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

/**
 * Keeps a line open to every browser that shows the orders page, and tells it when an order changes.
 * SseEmitter is Spring's name for one such open line (SSE: Server-Sent Events).
 */
@Component
public class LiveOrders {

    private record Viewer(UUID userId, boolean admin, SseEmitter line) {

        /** A customer hears only about their own orders. An admin hears about all of them. */
        boolean maySee(Order order) {
            return admin || order.getCustomerId().equals(userId);
        }
    }

    private final Set<Viewer> viewers = ConcurrentHashMap.newKeySet();

    // Each message is sent from its own light thread, so one slow browser never holds up an order or another browser.
    // Two messages can therefore arrive in the wrong order. That is why each one carries the order's version.
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    // volatile: a change made by one thread is seen by all the others at once
    private volatile boolean stopping;

    /** lifetime: how long the login token is still valid. After that the browser has to log in again. */
    SseEmitter open(UUID userId, boolean admin, Duration lifetime) {
        if (stopping) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The service is stopping");
        }
        // 0 or less would mean "never close"
        SseEmitter line = new SseEmitter(Math.max(1, lifetime.toMillis()));
        Viewer viewer = new Viewer(userId, admin, line);
        line.onCompletion(() -> viewers.remove(viewer));
        line.onTimeout(line::complete);

        viewers.add(viewer);
        // The page loads its orders after it hears this, so no change can slip in between.
        send(viewer, SseEmitter.event().name("connected").data("ok"));
        return line;
    }

    /** Runs only after the database has saved the change, so the page never shows something that was undone. */
    @TransactionalEventListener
    public void onOrderChanged(OrderChanged change) {
        OrderResponse forCustomer = OrderResponse.forCustomer(change.order());
        OrderResponse forAdmin = OrderResponse.forAdmin(change.order());
        for (Viewer viewer : viewers) {
            if (viewer.maySee(change.order())) {
                OrderResponse order = viewer.admin() ? forAdmin : forCustomer;
                threads.execute(() -> send(viewer,
                        SseEmitter.event().name("order").data(order, MediaType.APPLICATION_JSON)));
            }
        }
    }

    /** Says "still here" every 10 seconds, so both sides notice when the line is dead. */
    @Scheduled(fixedRate = 10_000)
    public void heartbeat() {
        for (Viewer viewer : viewers) {
            threads.execute(() -> send(viewer, SseEmitter.event().comment("still here")));
        }
    }

    /**
     * Hang up when this service stops, and take no new calls: the browsers call back within a second.
     * Otherwise the service would wait 30 seconds for the open lines to finish.
     */
    @EventListener(ContextClosedEvent.class)
    public void hangUp() {
        stopping = true;
        viewers.forEach(viewer -> viewer.line().complete());
    }

    private void send(Viewer viewer, SseEventBuilder message) {
        try {
            viewer.line().send(message);
        } catch (IOException | IllegalStateException e) {
            // the browser is gone. It calls again by itself when it comes back.
            viewers.remove(viewer);
        }
    }
}
