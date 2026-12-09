package com.example.hotelbooking.payment;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.dto.PaymentResponse;

@RestController
@RequestMapping("/payments")
public class PaymentController {
    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse pay(@Valid @RequestBody CreatePaymentRequest request) {
        return PaymentResponse.from(paymentService.pay(request));
    }

    @GetMapping("/{id}")
    public PaymentResponse findPayment(@PathVariable UUID id) {
        return PaymentResponse.from(paymentService.findPayment(id));
    }

    @GetMapping
    public List<PaymentResponse> listPayments(@RequestParam UUID bookingId) {
        return paymentService.listPayments(bookingId).stream().map(PaymentResponse::from).toList();
    }
}
