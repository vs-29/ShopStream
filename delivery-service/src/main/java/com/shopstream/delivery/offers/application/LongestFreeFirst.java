package com.shopstream.delivery.offers.application;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.riders.domain.Rider;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** All riders wait at the same store, so taking turns is fair: the one who has been free the longest goes first. */
@Component
public class LongestFreeFirst implements RiderChooser {

    @Override
    public Rider choose(List<Rider> candidates, Delivery delivery) {
        return candidates.stream().min(Comparator.comparing(Rider::getFreeSince)).orElseThrow();
    }
}
