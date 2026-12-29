package com.shopstream.delivery.riders.api;

import com.shopstream.delivery.riders.application.RiderChanged;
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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

/**
 * Keeps a line open to every rider and admin, like LiveOrders in the Order service.
 * The message only says "something changed", and the page then asks for the newest state. So it does not matter
 * when two messages arrive in the wrong order, and this one needs no version.
 */
@Component
public class LiveRiders {

    private record Viewer(UUID userId, boolean admin, SseEmitter line) {
    }

    private final Set<Viewer> viewers = ConcurrentHashMap.newKeySet();
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean stopping;

    /** lifetime: how long the login token is still valid. After that the browser has to log in again. */
    SseEmitter open(UUID userId, boolean admin, Duration lifetime) {
        if (stopping) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The service is stopping");
        }
        SseEmitter line = new SseEmitter(Math.max(1, lifetime.toMillis()));
        Viewer viewer = new Viewer(userId, admin, line);
        line.onCompletion(() -> viewers.remove(viewer));
        line.onTimeout(line::complete);

        viewers.add(viewer);
        send(viewer, SseEmitter.event().name("connected").data("ok"));
        return line;
    }

    /** Runs only after the database has saved the change. A rider hears only about themself, an admin about all. */
    @TransactionalEventListener
    public void onRiderChanged(RiderChanged change) {
        for (Viewer viewer : viewers) {
            if (viewer.admin() || viewer.userId().equals(change.riderId())) {
                threads.execute(() -> send(viewer, SseEmitter.event().name("changed").data("ok")));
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

    /** Hang up when this service stops, or it would wait 30 seconds for the open lines. */
    @EventListener(ContextClosedEvent.class)
    public void hangUp() {
        stopping = true;
        viewers.forEach(viewer -> viewer.line().complete());
    }

    private void send(Viewer viewer, SseEventBuilder message) {
        try {
            viewer.line().send(message);
        } catch (IOException | IllegalStateException e) {
            viewers.remove(viewer); // the browser is gone, and calls again by itself
        }
    }
}
