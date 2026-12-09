package com.example.hotelbooking.payment.processor;

import java.math.BigDecimal;

import org.springframework.stereotype.Component;

import com.example.hotelbooking.payment.PaymentMethod;

@Component
public class WalletPaymentProcessor extends PaymentProcessor {
    @Override
    public PaymentMethod method() {
        return PaymentMethod.WALLET;
    }

    @Override
    protected PaymentResult charge(BigDecimal amount, String paymentToken) {
        return simulate(paymentToken, "wallet");
    }
}
