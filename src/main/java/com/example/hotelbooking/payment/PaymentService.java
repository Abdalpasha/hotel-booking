package com.example.hotelbooking.payment;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingLock;
import com.example.hotelbooking.booking.BookingRepository;
import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.processor.PaymentProcessor;
import com.example.hotelbooking.payment.processor.PaymentResult;

@Service
public class PaymentService {
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final BookingLock bookingLock;
    private final Map<PaymentMethod, PaymentProcessor> processors = new EnumMap<>(PaymentMethod.class);

    public PaymentService(BookingRepository bookingRepository, PaymentRepository paymentRepository,
                          List<PaymentProcessor> paymentProcessors, BookingLock bookingLock) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.bookingLock = bookingLock;
        for (PaymentProcessor processor : paymentProcessors) {
            if (processors.put(processor.method(), processor) != null) {
                throw new IllegalStateException("Duplicate payment processor: " + processor.method());
            }
        }
    }

    public Payment pay(CreatePaymentRequest request) {
        return bookingLock.execute(request.bookingId(), () -> payBooking(request));
    }

    private Payment payBooking(CreatePaymentRequest request) {
        Booking booking = requireBooking(request.bookingId());
        if (booking.status() == BookingStatus.CANCELLED) {
            throw new ConflictException("Cancelled bookings cannot be paid");
        }
        boolean alreadyPaid = paymentRepository.findByBookingId(booking.id()).stream()
                .anyMatch(payment -> payment.status() == PaymentStatus.COMPLETED);
        if (alreadyPaid) {
            throw new ConflictException("Booking has already been paid");
        }
        if (booking.status() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Booking hold has expired. Please create a new booking");
        }
        PaymentProcessor processor = processors.get(request.method());
        if (processor == null) {
            throw new IllegalArgumentException("Unsupported payment method");
        }

        PaymentResult result = processor.process(booking.totalPrice(), request.paymentToken());
        if (result.status() == PaymentStatus.COMPLETED) {
            try {
                bookingRepository.confirm(booking.id());
            } catch (ConflictException exception) {
                if (requireBooking(booking.id()).status() != BookingStatus.EXPIRED) {
                    throw exception;
                }
                result = new PaymentResult(PaymentStatus.FAILED, null,
                        "Booking hold expired before payment confirmation");
            }
        }
        return paymentRepository.save(new Payment(UUID.randomUUID(), booking.id(), request.method(),
                booking.totalPrice(), result.status(), result.reference(), result.failureReason(), Instant.now()));
    }

    public Payment findPayment(UUID id) {
        return paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
    }

    public List<Payment> listPayments(UUID bookingId) {
        requireBooking(bookingId);
        return paymentRepository.findByBookingId(bookingId);
    }

    private Booking requireBooking(UUID id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }
}
