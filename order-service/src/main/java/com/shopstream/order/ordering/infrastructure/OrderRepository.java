package com.shopstream.order.ordering.infrastructure;

import com.shopstream.order.ordering.domain.Order;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    // @EntityGraph fetches the items in the same query, instead of one more query per order
    @EntityGraph(attributePaths = "items")
    List<Order> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    @Override
    @EntityGraph(attributePaths = "items")
    Optional<Order> findById(UUID id);

    @Query(value = "select nextval('order_number_seq')", nativeQuery = true)
    Long nextOrderNumber();
}
