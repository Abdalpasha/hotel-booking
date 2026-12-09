package com.example.hotelbooking.cancellation.policy;

import java.math.BigDecimal;

import com.example.hotelbooking.booking.Booking;

public interface CancellationPolicy {
    BigDecimal calculateFee(Booking booking);
}
