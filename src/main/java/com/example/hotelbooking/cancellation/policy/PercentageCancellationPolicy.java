package com.example.hotelbooking.cancellation.policy;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.hotelbooking.booking.Booking;

@Component
public class PercentageCancellationPolicy implements CancellationPolicy {
    private final BigDecimal percentage;

    public PercentageCancellationPolicy(
            @Value("${booking.cancellation.fee-percentage:10}") BigDecimal percentage) {
        if (percentage == null || percentage.signum() < 0 || percentage.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Cancellation percentage must be between 0 and 100");
        }
        this.percentage = percentage;
    }

    @Override
    public BigDecimal calculateFee(Booking booking) {
        return booking.totalPrice().multiply(percentage).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }
}
