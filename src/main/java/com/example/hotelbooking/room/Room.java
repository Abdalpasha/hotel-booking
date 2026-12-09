package com.example.hotelbooking.room;

import java.math.BigDecimal;
import java.util.UUID;

import com.example.hotelbooking.common.GuestParty;

public record Room(UUID id, UUID hotelId, String number, int maxAdults, int maxChildren,
                   BigDecimal pricePerNight) {
    public boolean canAccommodate(GuestParty guests) {
        return guests.adultCount() <= maxAdults && guests.childCount() <= maxChildren;
    }
}
