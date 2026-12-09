package com.example.hotelbooking.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingLock;
import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.booking.InMemoryBookingRepository;
import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.processor.CardPaymentProcessor;
import com.example.hotelbooking.payment.processor.PaymentProcessor;
import com.example.hotelbooking.payment.processor.PaymentResult;
import com.example.hotelbooking.payment.processor.UpiPaymentProcessor;
import com.example.hotelbooking.payment.processor.WalletPaymentProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentServiceTest {
    private final InMemoryBookingRepository bookings = new InMemoryBookingRepository(Clock.systemUTC());
    private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();
    private final PaymentService service = new PaymentService(bookings, payments,
            List.of(new UpiPaymentProcessor(), new CardPaymentProcessor(), new WalletPaymentProcessor()), new BookingLock());

    @ParameterizedTest
    @EnumSource(PaymentMethod.class)
    void recordsFailureThenAllowsSuccessfulRetryForEveryMethod(PaymentMethod method) {
        Booking booking = booking();
        String prefix = method.name().toLowerCase(Locale.ROOT);
        var failed = service.pay(new CreatePaymentRequest(booking.id(), method, prefix + "_fail"));
        assertEquals(PaymentStatus.FAILED, failed.status());
        assertNotNull(failed.failureReason());
        assertNull(failed.reference());

        var completed = service.pay(new CreatePaymentRequest(booking.id(), method, prefix + "_success"));
        assertEquals(PaymentStatus.COMPLETED, completed.status());
        assertEquals(method, completed.method());
        assertEquals(booking.totalPrice(), completed.amount());
        assertNotNull(completed.reference());
        assertNull(completed.failureReason());
        assertEquals(completed, service.findPayment(completed.id()));
        assertEquals(2, service.listPayments(booking.id()).size());
        assertThrows(ConflictException.class,
                () -> service.pay(new CreatePaymentRequest(booking.id(), method, prefix + "_success")));
        assertEquals(2, service.listPayments(booking.id()).size());
    }

    @Test
    void allowsChangingPaymentMethodAfterFailureButNotAfterSuccess() {
        Booking booking = booking();
        service.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.CARD, "card_fail"));
        service.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        assertThrows(ConflictException.class,
                () -> service.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.WALLET, "wallet_success")));
    }

    @Test
    void rejectsUnknownBookingsAndInvalidTokensWithoutRecordingPayments() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.pay(new CreatePaymentRequest(UUID.randomUUID(), PaymentMethod.UPI, "upi_success")));
        Booking booking = booking();
        for (String token : List.of("wallet_success", "invalid", " ")) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, token)));
        }
        assertTrue(service.listPayments(booking.id()).isEmpty());
        assertThrows(ResourceNotFoundException.class, () -> service.findPayment(UUID.randomUUID()));
        assertThrows(ResourceNotFoundException.class, () -> service.listPayments(UUID.randomUUID()));
    }

    @Test
    void keepsPaymentHistorySeparateForEachBooking() {
        Booking first = booking();
        Booking second = booking();
        var payment = service.pay(new CreatePaymentRequest(first.id(), PaymentMethod.UPI, "upi_success"));
        assertEquals(List.of(payment), service.listPayments(first.id()));
        assertTrue(service.listPayments(second.id()).isEmpty());
    }

    @Test
    void validatesAmountBeforeCallingMethodSpecificProcessor() {
        var processor = new UpiPaymentProcessor();
        assertThrows(IllegalArgumentException.class, () -> processor.process(BigDecimal.ZERO, "upi_success"));
        assertThrows(IllegalArgumentException.class, () -> processor.process(new BigDecimal("-1"), "upi_success"));
        assertThrows(IllegalArgumentException.class, () -> processor.process(null, "upi_success"));
    }

    @Test
    void chargesOnlyOnceWhenSeveralRequestsArriveTogether() throws Exception {
        Booking booking = booking();
        AtomicInteger charges = new AtomicInteger();
        PaymentProcessor processor = new PaymentProcessor() {
            @Override
            public PaymentMethod method() {
                return PaymentMethod.UPI;
            }

            @Override
            protected PaymentResult charge(BigDecimal amount, String token) {
                charges.incrementAndGet();
                return new PaymentResult(PaymentStatus.COMPLETED, "demo-reference", null);
            }
        };
        PaymentService concurrentService = new PaymentService(bookings, payments, List.of(processor), new BookingLock());
        var executor = Executors.newFixedThreadPool(10);
        var ready = new CountDownLatch(10);
        var start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                attempts.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start payments");
                    }
                    try {
                        concurrentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
                        return true;
                    } catch (ConflictException exception) {
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int successful = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(5, TimeUnit.SECONDS)) {
                    successful++;
                }
            }
            assertEquals(1, successful);
            assertEquals(1, charges.get());
            assertEquals(1, service.listPayments(booking.id()).size());
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private Booking booking() {
        LocalDate checkIn = LocalDate.now().plusDays(30);
        return bookings.reserve(new Booking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new StayDates(checkIn, checkIn.plusDays(3)), new GuestParty(2, List.of()),
                new BigDecimal("1999.99"), new BigDecimal("5999.97"),
                BookingStatus.PENDING_PAYMENT, Instant.now().plusSeconds(600), null));
    }
}
