package com.example.hotelbooking.payment.processor;

import com.example.hotelbooking.payment.PaymentStatus;

public record PaymentResult(PaymentStatus status, String reference, String failureReason) {
}
