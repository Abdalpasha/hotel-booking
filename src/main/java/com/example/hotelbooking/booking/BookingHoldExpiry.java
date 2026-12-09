package com.example.hotelbooking.booking;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BookingHoldExpiry {
    private final BookingRepository bookingRepository;

    public BookingHoldExpiry(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    @Scheduled(fixedDelayString = "${booking.hold-cleanup-interval-ms:30000}")
    public void expireUnpaidHolds() {
        bookingRepository.expireHolds();
    }
}
