package com.example.hotelbooking.booking;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.example.hotelbooking.cancellation.Cancellation;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;

@Repository
public class InMemoryBookingRepository implements BookingRepository {
    private final Map<UUID, Booking> bookings = new HashMap<>();
    private final Clock clock;

    public InMemoryBookingRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Booking reserve(Booking booking) {
        if (!isAvailable(booking.roomId(), booking.stay())) {
            throw new ConflictException("Room is already booked for these dates");
        }
        bookings.put(booking.id(), booking);
        return booking;
    }

    @Override
    public synchronized boolean isAvailable(UUID roomId, StayDates stay) {
        expireHolds();
        return bookings.values().stream().noneMatch(booking ->
                (booking.status() == BookingStatus.CONFIRMED || booking.status() == BookingStatus.PENDING_PAYMENT)
                        && booking.roomId().equals(roomId) && booking.stay().overlaps(stay));
    }

    @Override
    public synchronized Optional<Booking> findById(UUID id) {
        Booking booking = bookings.get(id);
        if (booking == null) {
            return Optional.empty();
        }
        Booking current = booking.expireIfNeeded(clock.instant());
        bookings.put(id, current);
        return Optional.of(current);
    }

    @Override
    public synchronized Booking cancel(UUID bookingId, Cancellation cancellation) {
        Booking booking = findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (booking.status() == BookingStatus.CANCELLED) {
            return booking;
        }
        Booking cancelled = booking.withCancellation(cancellation);
        bookings.put(bookingId, cancelled);
        return cancelled;
    }

    @Override
    public synchronized Booking confirm(UUID bookingId) {
        Booking booking = findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        Booking confirmed = booking.confirm();
        bookings.put(bookingId, confirmed);
        return confirmed;
    }

    @Override
    public synchronized int expireHolds() {
        Instant now = clock.instant();
        int expired = 0;
        for (var entry : bookings.entrySet()) {
            Booking current = entry.getValue();
            Booking updated = current.expireIfNeeded(now);
            if (current != updated) {
                entry.setValue(updated);
                expired++;
            }
        }
        return expired;
    }
}
