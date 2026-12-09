package com.example.hotelbooking.cancellation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingLock;
import com.example.hotelbooking.booking.BookingService;
import com.example.hotelbooking.booking.BookingStatus;
import com.example.hotelbooking.booking.InMemoryBookingRepository;
import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.cancellation.policy.CancellationPolicy;
import com.example.hotelbooking.cancellation.policy.PercentageCancellationPolicy;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.hotel.HotelSearchService;
import com.example.hotelbooking.hotel.HotelService;
import com.example.hotelbooking.hotel.InMemoryHotelRepository;
import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.dto.HotelSearchCriteria;
import com.example.hotelbooking.payment.InMemoryPaymentRepository;
import com.example.hotelbooking.payment.PaymentMethod;
import com.example.hotelbooking.payment.PaymentService;
import com.example.hotelbooking.payment.dto.CreatePaymentRequest;
import com.example.hotelbooking.payment.processor.UpiPaymentProcessor;
import com.example.hotelbooking.room.InMemoryRoomRepository;
import com.example.hotelbooking.room.Room;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CancellationServiceTest {
    private final InMemoryBookingRepository bookings = new InMemoryBookingRepository(Clock.systemUTC());
    private final InMemoryPaymentRepository payments = new InMemoryPaymentRepository();
    private final InMemoryRoomRepository rooms = new InMemoryRoomRepository();
    private final HotelService hotels = new HotelService(new InMemoryHotelRepository());
    private final BookingLock lock = new BookingLock();
    private final BookingService bookingService = new BookingService(rooms, bookings, Clock.systemUTC(), 600);
    private final PaymentService paymentService = new PaymentService(bookings, payments,
            List.of(new UpiPaymentProcessor()), lock);
    private final CancellationService service = service(new PercentageCancellationPolicy(new BigDecimal("10")));

    @Test
    void cancelsPaidBookingAndRestoresRoomAndSoldOutProperty() {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        HotelSearchService search = new HotelSearchService(hotels, rooms, bookings);
        var criteria = new HotelSearchCriteria(null, null, booking.stay().checkIn(), booking.stay().checkOut(),
                2, List.of(), null, null, null, null);
        assertTrue(search.search(criteria).isEmpty());

        Cancellation result = service.cancel(booking.id());
        assertEquals(new BigDecimal("30.00"), result.cancellationFee());
        assertEquals(new BigDecimal("300.03"), result.paidAmount());
        assertEquals(new BigDecimal("270.03"), result.refundAmount());
        assertEquals(new BigDecimal("0.00"), result.amountDue());
        assertEquals(BookingStatus.CANCELLED, bookingService.findBooking(booking.id()).status());
        assertTrue(bookings.isAvailable(booking.roomId(), booking.stay()));
        assertEquals(booking.hotelId(), search.search(criteria).get(0).hotel().id());
        assertEquals(1, rooms.findByHotelId(booking.hotelId()).size());
        assertEquals(1, hotels.listHotels().size());
        assertThrows(ConflictException.class,
                () -> paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success")));

        Booking replacement = bookingService.book(new CreateBookingRequest(booking.roomId(),
                booking.stay().checkIn(), booking.stay().checkOut(), 2, List.of()));
        assertEquals(BookingStatus.PENDING_PAYMENT, replacement.status());
        assertEquals(result, service.cancel(booking.id()));
        assertFalse(bookings.isAvailable(replacement.roomId(), replacement.stay()));
    }

    @Test
    void cancellingOneBookingLeavesOtherRoomsAndAdjacentStaysReserved() {
        Booking original = booking(LocalDate.now().plusDays(30));
        Booking adjacent = bookingService.book(new CreateBookingRequest(original.roomId(),
                original.stay().checkOut(), original.stay().checkOut().plusDays(2), 2, List.of()));
        Room otherRoom = rooms.save(new Room(UUID.randomUUID(), original.hotelId(), "102", 2, 0,
                new BigDecimal("100.01")));
        Booking otherBooking = bookingService.book(new CreateBookingRequest(otherRoom.id(),
                original.stay().checkIn(), original.stay().checkOut(), 2, List.of()));

        service.cancel(original.id());

        assertTrue(bookings.isAvailable(original.roomId(), original.stay()));
        assertFalse(bookings.isAvailable(adjacent.roomId(), adjacent.stay()));
        assertFalse(bookings.isAvailable(otherBooking.roomId(), otherBooking.stay()));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingService.findBooking(adjacent.id()).status());
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingService.findBooking(otherBooking.id()).status());
    }

    @Test
    void releasesUnpaidHoldWithoutCancellationFeeOrRefund() {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_fail"));
        Cancellation result = service.cancel(booking.id());
        assertEquals(new BigDecimal("0.00"), result.cancellationFee());
        assertEquals(new BigDecimal("0.00"), result.paidAmount());
        assertEquals(new BigDecimal("0.00"), result.refundAmount());
        assertEquals(new BigDecimal("0.00"), result.amountDue());
    }

    @Test
    void repeatedCancellationReturnsOriginalResultWithoutRecalculatingPolicy() {
        Booking booking = booking(LocalDate.now().plusDays(30));
        Cancellation first = service.cancel(booking.id());
        CancellationService changedPolicy = service(value -> {
            throw new IllegalStateException("Policy must not run again");
        });
        assertEquals(first, changedPolicy.cancel(booking.id()));
        assertEquals(first, service.findCancellation(booking.id()));
    }

    @Test
    void canPlugInAnotherPolicyWithoutChangingCancellationService() {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        Cancellation result = service(value -> BigDecimal.ZERO).cancel(booking.id());
        assertEquals(new BigDecimal("0.00"), result.cancellationFee());
        assertEquals(booking.totalPrice(), result.refundAmount());
    }

    @Test
    void cancellationOnCheckInDateIsRejectedWithoutReleasingRoom() {
        Booking booking = booking(LocalDate.now());
        assertThrows(ConflictException.class, () -> service.cancel(booking.id()));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingService.findBooking(booking.id()).status());
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
    }

    @Test
    void policyFailureDoesNotReleaseRoomOrSaveCancellation() {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        CancellationService failingPolicy = service(value -> {
            throw new IllegalStateException("Policy failed");
        });
        assertThrows(IllegalStateException.class, () -> failingPolicy.cancel(booking.id()));
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
        assertEquals(BookingStatus.CONFIRMED, bookingService.findBooking(booking.id()).status());
        assertThrows(ResourceNotFoundException.class, () -> service.findCancellation(booking.id()));
    }

    @ParameterizedTest
    @CsvSource({"-1", "301"})
    void invalidPolicyFeeDoesNotReleaseRoom(String fee) {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        assertThrows(IllegalStateException.class,
                () -> service(value -> new BigDecimal(fee)).cancel(booking.id()));
        assertFalse(bookings.isAvailable(booking.roomId(), booking.stay()));
    }

    @ParameterizedTest
    @CsvSource({"0,0.00", "10,0.01", "100,0.05"})
    void percentagePolicyHandlesZeroFullFeeAndCentRounding(String percentage, String expected) {
        Booking original = booking(LocalDate.now().plusDays(30));
        Booking tiny = new Booking(original.id(), original.hotelId(), original.roomId(), original.stay(),
                original.guests(), new BigDecimal("0.05"), new BigDecimal("0.05"),
                original.status(), original.holdExpiresAt(), null);
        var policy = new PercentageCancellationPolicy(new BigDecimal(percentage));
        assertEquals(new BigDecimal(expected), policy.calculateFee(tiny));
    }

    @Test
    void rejectsInvalidConfigurationAndUnknownBookings() {
        assertThrows(IllegalArgumentException.class, () -> new PercentageCancellationPolicy(new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> new PercentageCancellationPolicy(new BigDecimal("101")));
        assertThrows(ResourceNotFoundException.class, () -> service.cancel(UUID.randomUUID()));
        assertThrows(ResourceNotFoundException.class, () -> service.findCancellation(UUID.randomUUID()));
    }

    @Test
    void concurrentCancellationRequestsCalculateFeeOnlyOnce() throws Exception {
        Booking booking = booking(LocalDate.now().plusDays(30));
        paymentService.pay(new CreatePaymentRequest(booking.id(), PaymentMethod.UPI, "upi_success"));
        AtomicInteger calls = new AtomicInteger();
        CancellationService countingPolicy = service(value -> {
            calls.incrementAndGet();
            return new BigDecimal("30.00");
        });
        var executor = Executors.newFixedThreadPool(6);
        var start = new CountDownLatch(1);
        try {
            List<Future<Cancellation>> attempts = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                attempts.add(executor.submit(() -> {
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start cancellation");
                    }
                    return countingPolicy.cancel(booking.id());
                }));
            }
            start.countDown();
            Cancellation first = attempts.get(0).get(5, TimeUnit.SECONDS);
            for (Future<Cancellation> attempt : attempts) {
                assertEquals(first, attempt.get(5, TimeUnit.SECONDS));
            }
            assertEquals(1, calls.get());
            assertTrue(bookings.isAvailable(booking.roomId(), booking.stay()));
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private CancellationService service(CancellationPolicy policy) {
        return new CancellationService(bookings, payments, policy, lock);
    }

    private Booking booking(LocalDate checkIn) {
        var hotel = hotels.addHotel(new CreateHotelRequest("Cancellation Hotel", "City", "Central", "1 Road", null, null));
        Room room = rooms.save(new Room(UUID.randomUUID(), hotel.id(), "101", 2, 0, new BigDecimal("100.01")));
        return bookingService.book(new CreateBookingRequest(room.id(), checkIn, checkIn.plusDays(3), 2, List.of()));
    }
}
