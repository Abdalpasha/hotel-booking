package com.example.hotelbooking.hotel.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.example.hotelbooking.room.Room;

public record AvailableRoomResponse(UUID id, String number, int maxAdults, int maxChildren,
                                    BigDecimal pricePerNight, BigDecimal totalPrice) {
    public static AvailableRoomResponse from(Room room, long nights) {
        return new AvailableRoomResponse(room.id(), room.number(), room.maxAdults(), room.maxChildren(),
                room.pricePerNight(), room.pricePerNight().multiply(BigDecimal.valueOf(nights)));
    }
}
