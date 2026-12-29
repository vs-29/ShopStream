package com.shopstream.delivery.riders.infrastructure;

import com.shopstream.delivery.riders.domain.Rider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiderRepository extends JpaRepository<Rider, UUID> {

    Optional<Rider> findByPhone(String phone);

    boolean existsByPhone(String phone);

    List<Rider> findAllByOrderByName();
}
