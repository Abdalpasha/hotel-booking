package com.example.hotelbooking.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Payment(UUID id, UUID bookingId, PaymentMethod method, BigDecimal amount,
                      PaymentStatus status, String reference, String failureReason, Instant createdAt) {
}
