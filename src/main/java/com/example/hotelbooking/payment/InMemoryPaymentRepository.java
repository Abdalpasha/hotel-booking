package com.example.hotelbooking.payment;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Repository;

@Repository
public class InMemoryPaymentRepository implements PaymentRepository {
    private final Map<UUID, Payment> payments = new ConcurrentHashMap<>();

    @Override
    public Payment save(Payment payment) {
        payments.put(payment.id(), payment);
        return payment;
    }

    @Override
    public Optional<Payment> findById(UUID id) {
        return Optional.ofNullable(payments.get(id));
    }

    @Override
    public List<Payment> findByBookingId(UUID bookingId) {
        return payments.values().stream().filter(payment -> payment.bookingId().equals(bookingId))
                .sorted(Comparator.comparing(Payment::createdAt).thenComparing(Payment::id))
                .toList();
    }
}
