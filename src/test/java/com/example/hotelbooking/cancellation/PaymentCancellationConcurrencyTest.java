package com.example.hotelbooking.cancellation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingLock;
import com.example.hotelbooking.booking.BookingService;
import com.example.hotelbooking.booking.InMemoryBookingRepository;
import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.cancellation.policy.PercentageCancellationPolicy;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.payment.InMemoryPaymentRepository;
import com.example.hotelbooking.payment.PaymentMethod;
import com.example.hotelbooking.payment.PaymentService;
import com.example.hotelbooking.payment.PaymentStatus;
import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.processor.PaymentProcessor;
import com.example.hotelbooking.payment.processor.PaymentResult;
import com.example.hotelbooking.room.InMemoryRoomRepository;
import com.example.hotelbooking.room.Room;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentCancellationConcurrencyTest {
    private final InMemoryBookingRepository bookings = new InMemoryBookingRepository(Clock.systemUTC());
    private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();
    private final BookingLock lock = new BookingLock();
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch proceed = new CountDownLatch(1);
    private final AtomicInteger charges = new AtomicInteger();

    @Test
    void cancellationWaitsForPaymentAndIncludesItInRefund() throws Exception {
        Booking booking = booking();
        PaymentService paymentService = new PaymentService(bookings, payments, List.of(processor(true)), lock);
        var cancellations = new CancellationService(bookings, payments,
                new PercentageCancellationPolicy(new BigDecimal("10")), lock);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var payment = executor.submit(() -> paymentService.pay(request(booking)));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            var cancellation = executor.submit(() -> cancellations.cancel(booking.id()));
            assertThrows(TimeoutException.class, () -> cancellation.get(100, TimeUnit.MILLISECONDS));
            assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
            proceed.countDown();

            assertEquals(PaymentStatus.COMPLETED, payment.get(5, TimeUnit.SECONDS).status());
            Cancellation result = cancellation.get(5, TimeUnit.SECONDS);
            assertEquals(new BigDecimal("300.00"), result.paidAmount());
            assertEquals(new BigDecimal("270.00"), result.refundAmount());
            assertEquals(1, charges.get());
            assertTrue(bookings.isAvailable(booking.roomId(), booking.stay()));
        } finally {
            proceed.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void paymentWaitsForCancellationAndThenIsRejectedWithoutCharging() throws Exception {
        Booking booking = booking();
        PaymentService paymentService = new PaymentService(bookings, payments, List.of(processor(false)), lock);
        var cancellations = new CancellationService(bookings, payments,
                new PercentageCancellationPolicy(new BigDecimal("10")), lock);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var cancellation = executor.submit(() -> lock.execute(booking.id(), () -> {
                entered.countDown();
                awaitProceed();
                return cancellations.cancel(booking.id());
            }));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            var payment = executor.submit(() -> {
                assertThrows(ConflictException.class, () -> paymentService.pay(request(booking)));
            });
            assertThrows(TimeoutException.class, () -> payment.get(100, TimeUnit.MILLISECONDS));
            proceed.countDown();

            assertEquals(new BigDecimal("0.00"), cancellation.get(5, TimeUnit.SECONDS).paidAmount());
            payment.get(5, TimeUnit.SECONDS);
            assertEquals(0, charges.get());
            assertTrue(payments.findByBookingId(booking.id()).isEmpty());
            assertTrue(bookings.isAvailable(booking.roomId(), booking.stay()));
        } finally {
            proceed.countDown();
            executor.shutdownNow();
        }
    }

    private PaymentProcessor processor(boolean wait) {
        return new PaymentProcessor() {
            @Override
            public PaymentMethod method() {
                return PaymentMethod.UPI;
            }

            @Override
            protected PaymentResult charge(BigDecimal amount, String token) {
                charges.incrementAndGet();
                if (wait) {
                    entered.countDown();
                    awaitProceed();
                }
                return new PaymentResult(PaymentStatus.COMPLETED, "demo-reference", null);
            }
        };
    }

    private void awaitProceed() {
        try {
            if (!proceed.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent operation");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private Booking booking() {
        var rooms = new InMemoryRoomRepository();
        Room room = rooms.save(new Room(UUID.randomUUID(), UUID.randomUUID(), "101", 2, 0, new BigDecimal("100.00")));
        LocalDate checkIn = LocalDate.now().plusDays(30);
        return new BookingService(rooms, bookings, Clock.systemUTC(), 600).book(
                new CreateBookingRequest(room.id(), checkIn, checkIn.plusDays(3), 2, List.of()));
    }

    private CreatePaymentRequest request(Booking booking) {
        return new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success");
    }
}
