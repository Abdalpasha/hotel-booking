package com.example.hotelbooking.booking;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.cancellation.CancellationService;
import com.example.hotelbooking.cancellation.policy.PercentageCancellationPolicy;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.hotel.HotelSearchService;
import com.example.hotelbooking.hotel.HotelService;
import com.example.hotelbooking.hotel.InMemoryHotelRepository;
import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.dto.HotelSearchCriteria;
import com.example.hotelbooking.payment.InMemoryPaymentRepository;
import com.example.hotelbooking.payment.PaymentMethod;
import com.example.hotelbooking.payment.PaymentService;
import com.example.hotelbooking.payment.PaymentStatus;
import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.processor.PaymentProcessor;
import com.example.hotelbooking.payment.processor.PaymentResult;
import com.example.hotelbooking.payment.processor.UpiPaymentProcessor;
import com.example.hotelbooking.room.InMemoryRoomRepository;
import com.example.hotelbooking.room.Room;
import com.example.hotelbooking.support.MutableClock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingLifecycleTest {
    private final MutableClock clock = new MutableClock(Instant.now());
    private final InMemoryBookingRepository bookings = new InMemoryBookingRepository(clock);
    private final InMemoryRoomRepository rooms = new InMemoryRoomRepository();
    private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();
    private final HotelService hotels = new HotelService(new InMemoryHotelRepository());
    private final BookingLock lock = new BookingLock();
    private final BookingService bookingService = new BookingService(rooms, bookings, clock, 600);
    private final PaymentService paymentService = new PaymentService(
            bookings, payments, List.of(new UpiPaymentProcessor()), lock);
    private final CancellationService cancellations = new CancellationService(bookings, payments,
            new PercentageCancellationPolicy(new BigDecimal("10")), lock);

    @Test
    void createsTemporaryHoldInsteadOfConfirmedBooking() {
        Instant started = clock.instant();
        Booking booking = hold();
        assertEquals(BookingStatus.PENDING_PAYMENT, booking.status());
        assertEquals(started.plusSeconds(600), booking.holdExpiresAt());
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
        assertThrows(ConflictException.class, () -> bookingService.book(request(booking)));
    }

    @Test
    void failedPaymentCanBeRetriedWithoutExtendingHoldDeadline() {
        Booking booking = hold();
        clock.advance(Duration.ofMinutes(2));
        var failed = paymentService.pay(payment(booking, "upi_fail"));
        assertEquals(PaymentStatus.FAILED, failed.status());
        Booking pending = bookingService.findBooking(booking.id());
        assertEquals(BookingStatus.PENDING_PAYMENT, pending.status());
        assertEquals(booking.holdExpiresAt(), pending.holdExpiresAt());

        var completed = paymentService.pay(payment(booking, "upi_success"));
        assertEquals(PaymentStatus.COMPLETED, completed.status());
        assertEquals(BookingStatus.CONFIRMED, bookingService.findBooking(booking.id()).status());
    }

    @Test
    void paidConfirmedBookingNeverExpiresWithTheHoldTimer() {
        Booking booking = hold();
        paymentService.pay(payment(booking, "upi_success"));
        clock.advance(Duration.ofDays(1));

        assertEquals(0, bookings.expireHolds());
        assertEquals(BookingStatus.CONFIRMED, bookingService.findBooking(booking.id()).status());
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
    }

    @Test
    void releasesRoomAndPropertyAtTheExactDeadlineWithoutWaitingForCleanup() {
        Booking booking = hold();
        clock.advance(Duration.ofSeconds(600).minusNanos(1));
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
        clock.advance(Duration.ofNanos(1));
        assertTrue(bookings.isAvailable(booking.roomId(), booking.stay()));
        assertEquals(BookingStatus.EXPIRED, bookingService.findBooking(booking.id()).status());

        HotelSearchService search = new HotelSearchService(hotels, rooms, bookings);
        var criteria = new HotelSearchCriteria(null, null, booking.stay().checkIn(), booking.stay().checkOut(),
                2, List.of(), null, null, null, null);
        assertEquals(booking.roomId(), search.search(criteria).get(0).availableRooms().get(0).id());
    }

    @Test
    void refusesPaymentForExpiredHoldWithoutProcessingAnotherPayment() {
        Booking booking = hold();
        clock.advance(Duration.ofMinutes(10));
        assertThrows(ConflictException.class, () -> paymentService.pay(payment(booking, "upi_success")));
        assertTrue(payments.findByBookingId(booking.id()).isEmpty());
        assertEquals(BookingStatus.EXPIRED, bookingService.findBooking(booking.id()).status());
    }

    @Test
    void latePaymentResultCannotConfirmExpiredOrReallocatedRoom() {
        Booking booking = hold();
        AtomicReference<Booking> replacement = new AtomicReference<>();
        PaymentProcessor slowProcessor = new PaymentProcessor() {
            @Override
            public PaymentMethod method() {
                return PaymentMethod.UPI;
            }

            @Override
            protected PaymentResult charge(BigDecimal amount, String token) {
                clock.advance(Duration.ofMinutes(11));
                replacement.set(bookingService.book(request(booking)));
                return new PaymentResult(PaymentStatus.COMPLETED, "demo-late-reference", null);
            }
        };
        PaymentService delayedPayments = new PaymentService(bookings, payments, List.of(slowProcessor), lock);
        var result = delayedPayments.pay(payment(booking, "upi_success"));

        assertEquals(PaymentStatus.FAILED, result.status());
        assertEquals("Booking hold expired before payment confirmation", result.failureReason());
        assertEquals(BookingStatus.EXPIRED, bookingService.findBooking(booking.id()).status());
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingService.findBooking(replacement.get().id()).status());
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
    }

    @Test
    void cleanupExpiresOnlyUnpaidActiveHolds() {
        Booking unpaid = hold();
        Booking paid = hold();
        paymentService.pay(payment(paid, "upi_success"));
        Booking cancelled = hold();
        cancellations.cancel(cancelled.id());
        clock.advance(Duration.ofMinutes(10));

        new BookingHoldExpiry(bookings).expireUnpaidHolds();

        assertEquals(BookingStatus.EXPIRED, bookingService.findBooking(unpaid.id()).status());
        assertEquals(BookingStatus.CONFIRMED, bookingService.findBooking(paid.id()).status());
        assertEquals(BookingStatus.CANCELLED, bookingService.findBooking(cancelled.id()).status());
        assertEquals(0, bookings.expireHolds());
    }

    @Test
    void expiredHoldCannotBeCancelledOrRestoreItsOldReservation() {
        Booking original = hold();
        clock.advance(Duration.ofMinutes(10));
        Booking replacement = bookingService.book(request(original));

        assertThrows(ConflictException.class, () -> cancellations.cancel(original.id()));
        assertThrows(ConflictException.class, () -> paymentService.pay(payment(original, "upi_success")));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingService.findBooking(replacement.id()).status());
        assertFalse(bookings.isAvailable(replacement.roomId(), replacement.stay()));
    }

    @Test
    void acceptsPaymentImmediatelyBeforeDeadlineAndKeepsConfirmationAfterIt() {
        Booking booking = hold();
        clock.advance(Duration.ofSeconds(600).minusNanos(1));
        paymentService.pay(payment(booking, "upi_success"));
        clock.advance(Duration.ofSeconds(1));
        assertEquals(BookingStatus.CONFIRMED, bookingService.findBooking(booking.id()).status());
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsNonPositiveTimeoutConfiguration(long seconds) {
        assertThrows(IllegalArgumentException.class, () -> new BookingService(rooms, bookings, clock, seconds));
    }

    private Booking hold() {
        var hotel = hotels.addHotel(new CreateHotelRequest("Hold Hotel", "City-" + UUID.randomUUID(),
                "Central", "1 Road", null, null));
        var room = rooms.save(new Room(UUID.randomUUID(), hotel.id(), "101", 2, 0, new BigDecimal("1000.00")));
        LocalDate checkIn = LocalDate.now().plusDays(30);
        return bookingService.book(new CreateBookingRequest(room.id(), checkIn, checkIn.plusDays(2), 2, List.of()));
    }

    private CreateBookingRequest request(Booking booking) {
        return new CreateBookingRequest(booking.roomId(), booking.stay().checkIn(), booking.stay().checkOut(), 2, List.of());
    }

    private CreatePaymentRequest payment(Booking booking, String token) {
        return new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, token);
    }
}
