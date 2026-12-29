package com.shopstream.inventory.stock.application;

import com.shopstream.events.OrderPlaced;
import com.shopstream.events.StockRejected;
import com.shopstream.events.StockRejected.Reason;
import com.shopstream.events.StockReserved;
import com.shopstream.inventory.catalogue.domain.Product;
import com.shopstream.inventory.catalogue.infrastructure.ProductRepository;
import com.shopstream.inventory.messaging.OutboxWriter;
import com.shopstream.inventory.stock.domain.StockReservation;
import com.shopstream.inventory.stock.domain.StoreStock;
import com.shopstream.inventory.stock.infrastructure.StockReservationRepository;
import com.shopstream.inventory.stock.infrastructure.StoreStockRepository;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Sets the items of an order aside: all of them, or none. The answer goes out through the outbox. */
@Service
public class ReservationService {

    private final ProductRepository products;
    private final StoreStockRepository stocks;
    private final StockReservationRepository reservations;
    private final OutboxWriter outbox;
    private final Clock clock;

    public ReservationService(ProductRepository products, StoreStockRepository stocks,
                              StockReservationRepository reservations, OutboxWriter outbox, Clock clock) {
        this.products = products;
        this.stocks = stocks;
        this.reservations = reservations;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** MANDATORY: runs inside the listener's transaction, so the stock and "event handled" are saved together. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(OrderPlaced order) {
        List<UUID> productIds = order.lines().stream().map(OrderPlaced.Line::productId).toList();

        // the products we sell, and what is on the shelf. A map finds each one by its product id.
        Map<UUID, Product> catalogue = new HashMap<>();
        products.findAllById(productIds).stream()
                .filter(p -> !p.isHidden())
                .forEach(p -> catalogue.put(p.getId(), p));
        Map<UUID, StoreStock> shelf = new HashMap<>();
        stocks.findByStoreIdAndProductIdInOrderByProductId(order.storeId(), productIds)
                .forEach(s -> shelf.put(s.getProductId(), s));

        // never charge a price the customer did not see
        for (OrderPlaced.Line line : order.lines()) {
            Product product = catalogue.get(line.productId());
            if (product != null && product.getPrice() != line.unitPrice()) {
                reject(order, line, Reason.PRICE_CHANGED, catalogue, shelf);
                return;
            }
        }

        // check every item first, and only then take them
         for (OrderPlaced.Line line : order.lines()) {
             if (available(line, catalogue, shelf)<line.qty()) {
                 reject(order, line, Reason.OUT_OF_STOCK, catalogue, shelf);
                 return;
             }
         }
         for (OrderPlaced.Line line : order.lines()) {
             shelf.get(line.productId()).change(-line.qty());
         }


        List<StockReservation.Line> lines = order.lines().stream()
                .map(l -> new StockReservation.Line(l.productId(), l.qty()))
                .toList();
        StockReservation reservation = reservations.save(
                new StockReservation(order.orderId(), order.storeId(), lines, clock.instant()));
        outbox.add(StockReserved.TYPE, order.orderId(),
                new StockReserved(order.orderId(), reservation.getId(), order.totalAmount(), order.payBefore()));
    }

    /** The order was cancelled: put its items back on the shelf, exactly once. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(UUID orderId) {
        StockReservation reservation = reservations.findByOrderId(orderId).orElse(null);
        if (reservation == null) {
            return; // the order was cancelled because nothing could be reserved, so there is nothing to put back
        }

        List<UUID> productIds = reservation.getLines().stream().map(StockReservation.Line::productId).toList();
        Map<UUID, StoreStock> shelf = new HashMap<>();
        stocks.findByStoreIdAndProductIdInOrderByProductId(reservation.getStoreId(), productIds)
                .forEach(s -> shelf.put(s.getProductId(), s));

        // ---- P5, YOUR TURN, part 2: put the items back, but only once ---

         if (reservation.getStatus() != StockReservation.Status.RESERVED) {
             return;
         }
         for (StockReservation.Line line : reservation.getLines()) {
             shelf.get(line.productId()).change(line.quantity());
         }
         reservation.markReleased();
    }

    /** How many we can sell. A product that is hidden, or was never stocked here, counts as 0. */
    private int available(OrderPlaced.Line line, Map<UUID, Product> catalogue, Map<UUID, StoreStock> shelf) {
        StoreStock stock = shelf.get(line.productId());
        return stock == null || !catalogue.containsKey(line.productId()) ? 0 : stock.getAvailableQty();
    }

    private void reject(OrderPlaced order, OrderPlaced.Line line, Reason reason,
                        Map<UUID, Product> catalogue, Map<UUID, StoreStock> shelf) {
        Product product = catalogue.get(line.productId());
        Long currentPrice = product == null ? null : product.getPrice();
        outbox.add(StockRejected.TYPE, order.orderId(), new StockRejected(order.orderId(), reason,
                line.productId(), line.qty(), available(line, catalogue, shelf), currentPrice));
    }
}
