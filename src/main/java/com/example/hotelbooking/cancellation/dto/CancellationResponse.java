package com.example.hotelbooking.cancellation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.cancellation.Cancellation;

public record CancellationResponse(UUID id, UUID bookingId, BookingStatus status, BigDecimal cancellationFee,
                                   BigDecimal paidAmount, BigDecimal refundAmount, BigDecimal amountDue,
                                   Instant cancelledAt) {
    public static CancellationResponse from(Cancellation cancellation) {
        return new CancellationResponse(cancellation.id(), cancellation.bookingId(), BookingStatus.CANCELLED,
                cancellation.cancellationFee(), cancellation.paidAmount(), cancellation.refundAmount(),
                cancellation.amountDue(), cancellation.cancelledAt());
    }
}
