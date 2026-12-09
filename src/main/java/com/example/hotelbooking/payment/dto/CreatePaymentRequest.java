package com.example.hotelbooking.payment.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.example.hotelbooking.payment.PaymentMethod;

public record CreatePaymentRequest(
        @NotNull UUID bookingId,
        @NotNull PaymentMethod method,
        @NotBlank @Size(max = 200) String paymentToken
) {
}
