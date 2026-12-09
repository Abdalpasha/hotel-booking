package com.example.hotelbooking.cancellation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingLock;
import com.example.hotelbooking.booking.BookingRepository;
import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.cancellation.policy.CancellationPolicy;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.payment.Payment;
import com.example.hotelbooking.payment.PaymentRepository;
import com.example.hotelbooking.payment.PaymentStatus;

@Service
public class CancellationService {
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final CancellationPolicy cancellationPolicy;
    private final BookingLock bookingLock;

    public CancellationService(BookingRepository bookingRepository, PaymentRepository paymentRepository,
                               CancellationPolicy cancellationPolicy, BookingLock bookingLock) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.cancellationPolicy = cancellationPolicy;
        this.bookingLock = bookingLock;
    }

    public Cancellation cancel(UUID bookingId) {
        return bookingLock.execute(bookingId, () -> cancelBooking(bookingId));
    }

    private Cancellation cancelBooking(UUID bookingId) {
        Booking booking = requireBooking(bookingId);
        if (booking.cancellation() != null) {
            return booking.cancellation();
        }
        if (booking.status() == BookingStatus.EXPIRED) {
            throw new ConflictException("Booking hold has already expired");
        }
        if (!LocalDate.now().isBefore(booking.stay().checkIn())) {
            throw new ConflictException("Cancellation is only allowed before the check-in date");
        }

        BigDecimal fee = booking.status() == BookingStatus.PENDING_PAYMENT
                ? BigDecimal.ZERO : cancellationPolicy.calculateFee(booking);
        if (fee == null || fee.signum() < 0 || fee.compareTo(booking.totalPrice()) > 0) {
            throw new IllegalStateException("Cancellation policy returned an invalid fee");
        }
        fee = fee.setScale(2, RoundingMode.HALF_UP);
        BigDecimal paid = paymentRepository.findByBookingId(bookingId).stream()
                .filter(payment -> payment.status() == PaymentStatus.COMPLETED)
                .map(Payment::amount).reduce(new BigDecimal("0.00"), BigDecimal::add);
        BigDecimal refund = paid.subtract(fee).max(BigDecimal.ZERO).setScale(2);
        BigDecimal amountDue = fee.subtract(paid).max(BigDecimal.ZERO).setScale(2);
        Cancellation cancellation = new Cancellation(UUID.randomUUID(), bookingId, fee, paid, refund,
                amountDue, Instant.now());

        return bookingRepository.cancel(bookingId, cancellation).cancellation();
    }

    public Cancellation findCancellation(UUID bookingId) {
        Cancellation cancellation = requireBooking(bookingId).cancellation();
        if (cancellation == null) {
            throw new ResourceNotFoundException("Booking has not been cancelled");
        }
        return cancellation;
    }

    private Booking requireBooking(UUID bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }
}
