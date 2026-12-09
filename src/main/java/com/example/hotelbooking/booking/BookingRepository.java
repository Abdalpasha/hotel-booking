package com.example.hotelbooking.booking;

import java.util.Optional;
import java.util.UUID;

import com.example.hotelbooking.cancellation.Cancellation;
import com.example.hotelbooking.common.StayDates;

public interface BookingRepository {
    // Checks for overlapping bookings and saves as one atomic operation.
    Booking reserve(Booking booking);

    boolean isAvailable(UUID roomId, StayDates stay);

    Optional<Booking> findById(UUID id);

    Booking cancel(UUID bookingId, Cancellation cancellation);

    Booking confirm(UUID bookingId);

    int expireHolds();
}
