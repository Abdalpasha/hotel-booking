package com.example.hotelbooking.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.example.hotelbooking.payment.Payment;
import com.example.hotelbooking.payment.PaymentMethod;
import com.example.hotelbooking.payment.PaymentStatus;

public record PaymentResponse(UUID id, UUID bookingId, PaymentMethod method, BigDecimal amount,
                              PaymentStatus status, String reference, String failureReason, Instant createdAt) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.id(), payment.bookingId(), payment.method(), payment.amount(),
                payment.status(), payment.reference(), payment.failureReason(), payment.createdAt());
    }
}
