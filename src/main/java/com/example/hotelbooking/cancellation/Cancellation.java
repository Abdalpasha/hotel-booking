package com.example.hotelbooking.cancellation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Cancellation(UUID id, UUID bookingId, BigDecimal cancellationFee, BigDecimal paidAmount,
                           BigDecimal refundAmount, BigDecimal amountDue, Instant cancelledAt) {
}
