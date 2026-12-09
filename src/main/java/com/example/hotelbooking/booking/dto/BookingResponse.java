package com.example.hotelbooking.booking.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.common.GuestParty;

public record BookingResponse(UUID id, UUID hotelId, UUID roomId, LocalDate checkIn, LocalDate checkOut,
                              GuestParty guests, BigDecimal pricePerNight, BigDecimal totalPrice,
                              boolean propertySoldOut, String warning, BookingStatus status, Instant holdExpiresAt) {
    public static BookingResponse from(Booking booking, boolean propertySoldOut) {
        return new BookingResponse(booking.id(), booking.hotelId(), booking.roomId(),
                booking.stay().checkIn(), booking.stay().checkOut(), booking.guests(),
                booking.pricePerNight(), booking.totalPrice(), propertySoldOut,
                propertySoldOut ? "Property sold out for the selected dates" : null, booking.status(), booking.holdExpiresAt());
    }
}
