package com.example.hotelbooking.hotel.dto;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import com.example.hotelbooking.hotel.Hotel;

public record HotelResponse(UUID id, String name, String city, String locality, String address,
                            Set<String> amenities, BigDecimal rating) {
    public static HotelResponse from(Hotel hotel) {
        return new HotelResponse(hotel.id(), hotel.name(), hotel.city(), hotel.locality(), hotel.address(),
                hotel.amenities(), hotel.rating());
    }
}
