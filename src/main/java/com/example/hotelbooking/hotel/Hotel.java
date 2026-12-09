package com.example.hotelbooking.hotel;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

public record Hotel(UUID id, String name, String city, String locality, String address,
                    Set<String> amenities, BigDecimal rating) {
    public Hotel {
        amenities = Set.copyOf(amenities);
    }
}
