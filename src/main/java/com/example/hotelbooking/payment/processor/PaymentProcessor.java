package com.example.hotelbooking.payment.processor;

import java.math.BigDecimal;
import java.util.UUID;

import com.example.hotelbooking.payment.PaymentMethod;
import com.example.hotelbooking.payment.PaymentStatus;

public abstract class PaymentProcessor {
    public abstract PaymentMethod method();

    public final PaymentResult process(BigDecimal amount, String paymentToken) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive");
        }
        if (paymentToken == null || paymentToken.isBlank()) {
            throw new IllegalArgumentException("Payment token is required");
        }
        return charge(amount, paymentToken.strip());
    }

    protected abstract PaymentResult charge(BigDecimal amount, String paymentToken);

    protected final PaymentResult simulate(String paymentToken, String prefix) {
        if (paymentToken.equals(prefix + "_success")) {
            return new PaymentResult(PaymentStatus.COMPLETED, "demo-" + prefix + "-" + UUID.randomUUID(), null);
        }
        if (paymentToken.equals(prefix + "_fail")) {
            return new PaymentResult(PaymentStatus.FAILED, null, "Simulated payment declined");
        }
        throw new IllegalArgumentException("Use " + prefix + "_success or " + prefix + "_fail for this demo");
    }
}
