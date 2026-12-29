package com.shopstream.delivery.offers.application;

import com.shopstream.delivery.deliveries.domain.Delivery;
import com.shopstream.delivery.riders.domain.Rider;
import java.util.List;

/**
 * Who should be asked first? This is the only place that decides it.
 * With several stores, another class could choose the nearest rider, and nothing else would have to change.
 */
public interface RiderChooser {

    /** candidates: free riders, at least one. */
    Rider choose(List<Rider> candidates, Delivery delivery);
}
