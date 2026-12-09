package com.example.hotelbooking.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.example.hotelbooking.cancellation.Cancellation;
import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.common.exception.ConflictException;

public record Booking(UUID id, UUID hotelId, UUID roomId, StayDates stay, GuestParty guests,
                      BigDecimal pricePerNight, BigDecimal totalPrice, BookingStatus status,
                      Instant holdExpiresAt, Cancellation cancellation) {
    public Booking expireIfNeeded(Instant now) {
        if (status == BookingStatus.PENDING_PAYMENT && !now.isBefore(holdExpiresAt)) {
            return new Booking(id, hotelId, roomId, stay, guests, pricePerNight, totalPrice,
                    BookingStatus.EXPIRED, holdExpiresAt, null);
        }
        return this;
    }

    public Booking confirm() {
        if (status != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Only an active unpaid hold can be confirmed");
        }
        return new Booking(id, hotelId, roomId, stay, guests, pricePerNight, totalPrice,
                BookingStatus.CONFIRMED, holdExpiresAt, null);
    }

    public Booking withCancellation(Cancellation result) {
        if (result == null || !id.equals(result.bookingId())) {
            throw new IllegalArgumentException("Cancellation must belong to this booking");
        }
        if (status != BookingStatus.PENDING_PAYMENT && status != BookingStatus.CONFIRMED) {
            throw new ConflictException("Only an active booking can be cancelled");
        }
        return new Booking(id, hotelId, roomId, stay, guests, pricePerNight, totalPrice,
                BookingStatus.CANCELLED, holdExpiresAt, result);
    }
}
