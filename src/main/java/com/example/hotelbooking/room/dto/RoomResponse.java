package com.example.hotelbooking.room.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.example.hotelbooking.room.Room;

public record RoomResponse(UUID id, UUID hotelId, String number, int maxAdults, int maxChildren,
                           BigDecimal pricePerNight) {
    public static RoomResponse from(Room room) {
        return new RoomResponse(room.id(), room.hotelId(), room.number(), room.maxAdults(),
                room.maxChildren(), room.pricePerNight());
    }
}
