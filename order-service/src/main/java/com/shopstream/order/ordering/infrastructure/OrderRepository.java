package com.shopstream.order.ordering.infrastructure;

import com.shopstream.order.ordering.domain.Order;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    // @EntityGraph fetches the items in the same query, instead of one more query per order
    @EntityGraph(attributePaths = "items")
    List<Order> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    // Two steps for the admin's list: first the ids of the newest orders, then those orders with their items.
    // In one step, Hibernate would have to read every order into memory before it could count off the first 50.
    @Query("select o.id from Order o order by o.createdAt desc")
    List<UUID> findNewestIds(Limit limit);

    @EntityGraph(attributePaths = "items")
    List<Order> findByIdInOrderByCreatedAtDesc(List<UUID> ids);

    /** Orders that were placed before this time and still have no answer. Oldest first. */
    @Query("select o.id from Order o where o.status = OrderStatus.PLACED and o.createdAt < :time order by o.createdAt")
    List<UUID> findStillPlaced(Instant time, Limit limit);

    @Override
    @EntityGraph(attributePaths = "items")
    Optional<Order> findById(UUID id);

    @Query(value = "select nextval('order_number_seq')", nativeQuery = true)
    Long nextOrderNumber();
}
