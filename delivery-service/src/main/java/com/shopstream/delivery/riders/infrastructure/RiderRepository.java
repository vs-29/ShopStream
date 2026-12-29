package com.shopstream.delivery.riders.infrastructure;

import com.shopstream.delivery.riders.domain.Rider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RiderRepository extends JpaRepository<Rider, UUID> {

    Optional<Rider> findByPhone(String phone);

    boolean existsByPhone(String phone);

    List<Rider> findAllByOrderByName();

    /** The queue of free riders. Whoever is being asked about an order right now is left out. */
    @Query("""
            select r from Rider r where r.status = RiderStatus.AVAILABLE
            and not exists (select 1 from Offer o where o.riderId = r.id and o.status = OfferStatus.OFFERED)
            order by r.freeSince""")
    List<Rider> findFreeWithoutOffer();
}
