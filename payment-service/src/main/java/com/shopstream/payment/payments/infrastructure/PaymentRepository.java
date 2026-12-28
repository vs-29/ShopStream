package com.shopstream.payment.payments.infrastructure;

import com.shopstream.payment.payments.domain.Payment;
import com.shopstream.payment.payments.domain.PaymentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    boolean existsByOrderId(UUID orderId);

    Optional<Payment> findByOrderId(UUID orderId);

    List<Payment> findTop100ByStatusOrderByCreatedAt(PaymentStatus status);
}
