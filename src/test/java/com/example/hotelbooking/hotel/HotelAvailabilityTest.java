package com.example.hotelbooking.hotel;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.example.hotelbooking.booking.BookingService;
import com.example.hotelbooking.booking.InMemoryBookingRepository;
import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.dto.HotelSearchCriteria;
import com.example.hotelbooking.room.InMemoryRoomRepository;
import com.example.hotelbooking.room.Room;
import com.example.hotelbooking.room.RoomService;
import com.example.hotelbooking.room.dto.CreateRoomRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotelAvailabilityTest {
    private final HotelService hotels = new HotelService(new InMemoryHotelRepository());
    private final InMemoryRoomRepository rooms = new InMemoryRoomRepository();
    private final InMemoryBookingRepository reservations = new InMemoryBookingRepository(Clock.systemUTC());
    private final BookingService bookings = new BookingService(rooms, reservations, Clock.systemUTC(), 600);
    private final HotelSearchService search = new HotelSearchService(hotels, rooms, reservations);
    private final LocalDate checkIn = LocalDate.now().plusDays(30);
    private final LocalDate checkOut = checkIn.plusDays(3);

    @Test
    void combinesAllFiltersAndReturnsOnlyMatchingRoomsWithExactTotals() {
        Hotel hotel = hotel("Lake View", Set.of(" wifi ", "POOL"), "4.5");
        Room matching = room(hotel, "101", 2, 2, "2500.10");
        room(hotel, "102", 1, 0, "2000.00");
        room(hotel, "103", 2, 2, "4000.00");
        Hotel lowRating = hotel("Low Rating", Set.of("WIFI", "POOL"), "3.0");
        room(lowRating, "101", 2, 2, "2500.10");
        Hotel lacksPool = hotel("No Pool", Set.of("WIFI"), "5.0");
        room(lacksPool, "101", 2, 2, "2500.10");

        var criteria = new HotelSearchCriteria(" bengaluru ", " WHITEFIELD ", checkIn, checkOut,
                2, List.of(5, 12), new BigDecimal("2500.10"), new BigDecimal("2500.10"),
                Set.of("wifi", " pool "), new BigDecimal("4.5"));
        var result = search.search(criteria);

        assertEquals(1, result.size());
        assertEquals(hotel.id(), result.get(0).hotel().id());
        assertEquals(1, result.get(0).availableRooms().size());
        assertEquals(matching.id(), result.get(0).availableRooms().get(0).id());
        assertEquals(new BigDecimal("7500.30"), result.get(0).availableRooms().get(0).totalPrice());
    }

    @Test
    void excludesHotelsWithoutRoomsAndDoesNotCombineCapacityAndPriceAcrossRooms() {
        hotel("Empty Hotel", Set.of(), null);
        Hotel split = hotel("Split", Set.of(), null);
        room(split, "Cheap but small", 1, 0, "1000.00");
        room(split, "Large but expensive", 3, 2, "5000.00");

        var criteria = new HotelSearchCriteria(null, null, checkIn, checkOut, 2, List.of(),
                null, new BigDecimal("2000"), null, null);
        assertTrue(search.search(criteria).isEmpty());
    }

    @Test
    void excludesUnratedHotelsOnlyWhenRatingIsRequested() {
        Hotel unrated = hotel("Unrated", Set.of(), null);
        room(unrated, "101", 2, 0, "1000.00");
        assertEquals(1, search.search(criteria(checkIn, checkOut)).size());
        var ratedOnly = new HotelSearchCriteria(null, null, checkIn, checkOut, 1, null,
                null, null, null, BigDecimal.ZERO);
        assertTrue(search.search(ratedOnly).isEmpty());
    }

    @Test
    void blocksEveryOverlappingDateRangeButAllowsCheckoutDayArrival() {
        Hotel hotel = hotel("Hotel", Set.of(), null);
        Room room = room(hotel, "101", 2, 1, "1000.00");
        bookings.book(request(room, checkIn, checkOut, 2, List.of()));

        List<StayDates> overlaps = List.of(
                new StayDates(checkIn, checkOut),
                new StayDates(checkIn.minusDays(1), checkIn.plusDays(1)),
                new StayDates(checkOut.minusDays(1), checkOut.plusDays(1)),
                new StayDates(checkIn.plusDays(1), checkOut.minusDays(1)),
                new StayDates(checkIn.minusDays(1), checkOut.plusDays(1)));
        for (StayDates stay : overlaps) {
            assertTrue(search.search(criteria(stay.checkIn(), stay.checkOut())).isEmpty());
        }
        assertEquals(1, search.search(criteria(checkOut, checkOut.plusDays(2))).size());
        assertEquals(1, search.search(criteria(checkIn.minusDays(2), checkIn)).size());
    }

    @Test
    void requiresOneRoomToBeAvailableForTheWholeStay() {
        Hotel hotel = hotel("Hotel", Set.of(), null);
        Room first = room(hotel, "101", 2, 0, "1000.00");
        Room second = room(hotel, "102", 2, 0, "1000.00");
        bookings.book(request(first, checkIn, checkIn.plusDays(1), 1, List.of()));
        bookings.book(request(second, checkIn.plusDays(1), checkOut, 1, List.of()));

        assertTrue(search.search(criteria(checkIn, checkOut)).isEmpty());
    }

    @Test
    void keepsPropertyVisibleWhileAnotherSuitableRoomIsAvailable() {
        Hotel hotel = hotel("Hotel", Set.of(), null);
        Room booked = room(hotel, "101", 2, 0, "1000.00");
        Room available = room(hotel, "102", 2, 0, "1500.00");
        bookings.book(request(booked, checkIn, checkOut, 1, List.of()));

        var result = search.search(criteria(checkIn, checkOut));
        assertEquals(1, result.size());
        assertEquals(List.of(available.id()), result.get(0).availableRooms().stream().map(r -> r.id()).toList());
    }

    @Test
    void countsAgesUnder18AsChildrenAnd18OrAboveAsAdults() {
        Room room = room(hotel("Hotel", Set.of(), null), "101", 2, 1, "1000.00");
        assertTrue(room.canAccommodate(new GuestParty(2, List.of(17))));
        assertTrue(room.canAccommodate(new GuestParty(1, List.of(0, 18))));
        assertFalse(room.canAccommodate(new GuestParty(2, List.of(18))));
        assertFalse(room.canAccommodate(new GuestParty(1, List.of(5, 6))));

        assertThrows(IllegalArgumentException.class,
                () -> bookings.book(request(room, checkIn, checkOut, 2, List.of(18))));
    }

    @Test
    void savesServerCalculatedBookingPriceAndRejectsOverlappingReservations() {
        Room room = room(hotel("Hotel", Set.of(), null), "101", 2, 1, "1999.99");
        var booking = bookings.book(request(room, checkIn, checkOut, 2, List.of(8)));
        assertEquals(new BigDecimal("5999.97"), booking.totalPrice());
        assertEquals(booking, bookings.findBooking(booking.id()));
        assertThrows(ConflictException.class,
                () -> bookings.book(request(room, checkIn, checkOut, 1, List.of())));
        bookings.book(request(room, checkOut, checkOut.plusDays(1), 1, List.of()));
    }

    @Test
    void reportsSoldOutOnlyAfterLastAvailableRoomIsBookedAndKeepsInventory() {
        Hotel hotel = hotel("Hotel", Set.of(), null);
        Room first = room(hotel, "101", 2, 1, "1000.00");
        Room second = room(hotel, "102", 1, 0, "1500.00");
        var firstBooking = bookings.book(request(first, checkIn, checkOut, 2, List.of(5)));

        assertFalse(bookings.isPropertySoldOut(firstBooking));
        var roomConflict = assertThrows(ConflictException.class,
                () -> bookings.book(request(first, checkIn, checkOut, 1, List.of())));
        assertTrue(roomConflict.getMessage().contains("choose another room"));

        var lastBooking = bookings.book(request(second, checkIn, checkOut, 1, List.of()));
        assertTrue(bookings.isPropertySoldOut(lastBooking));
        assertTrue(bookings.isPropertySoldOut(firstBooking));
        var propertyConflict = assertThrows(ConflictException.class,
                () -> bookings.book(request(first, checkIn, checkOut, 1, List.of())));
        assertEquals("Property sold out for the selected dates", propertyConflict.getMessage());

        assertTrue(search.search(criteria(checkIn, checkOut)).isEmpty());
        assertEquals(1, search.search(criteria(checkOut, checkOut.plusDays(2))).size());
        assertEquals(2, rooms.findByHotelId(hotel.id()).size());
        assertEquals(List.of(hotel), hotels.listHotels());
    }

    @Test
    void soldOutStatusIsSpecificToTheRequestedStay() {
        Room room = room(hotel("Hotel", Set.of(), null), "101", 2, 0, "1000.00");
        var first = bookings.book(request(room, checkIn, checkIn.plusDays(1), 1, List.of()));
        var later = bookings.book(request(room, checkOut, checkOut.plusDays(1), 1, List.of()));
        assertTrue(bookings.isPropertySoldOut(first));
        assertTrue(bookings.isPropertySoldOut(later));
        assertEquals(1, search.search(criteria(checkIn.plusDays(1), checkOut)).size());
    }

    @Test
    void acceptsOnlyOneOfSeveralConcurrentBookingsForTheSameRoom() throws Exception {
        Room room = room(hotel("Hotel", Set.of(), null), "101", 2, 0, "1000.00");
        var executor = Executors.newFixedThreadPool(12);
        var ready = new CountDownLatch(12);
        var start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                attempts.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start bookings");
                    }
                    try {
                        bookings.book(request(room, checkIn, checkOut, 1, List.of()));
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
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void rejectsInvalidDatesAndGuestDetails() {
        assertThrows(IllegalArgumentException.class, () -> new StayDates(checkIn, checkIn));
        assertThrows(IllegalArgumentException.class, () -> new StayDates(checkOut, checkIn));
        assertThrows(IllegalArgumentException.class,
                () -> new StayDates(LocalDate.now().minusDays(1), checkOut));
        assertThrows(IllegalArgumentException.class, () -> new GuestParty(0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new GuestParty(1, List.of(-1)));
        assertThrows(IllegalArgumentException.class, () -> new GuestParty(1, List.of(121)));
    }

    @Test
    void rejectsReversedPriceRange() {
        var criteria = new HotelSearchCriteria(null, null, checkIn, checkOut, null, null,
                new BigDecimal("2000"), new BigDecimal("1000"), null, null);
        assertThrows(IllegalArgumentException.class, () -> search.search(criteria));
    }

    @Test
    void rejectsUnknownHotelsAndDuplicateRoomNumbers() {
        var hotelRepository = new InMemoryHotelRepository();
        RoomService service = new RoomService(hotelRepository, rooms);
        var request = new CreateRoomRequest("101", 2, 0, new BigDecimal("1000.00"));
        assertThrows(ResourceNotFoundException.class, () -> service.addRoom(UUID.randomUUID(), request));
        Hotel hotel = hotel("Hotel", Set.of(), null);
        hotelRepository.save(hotel);
        service.addRoom(hotel.id(), request);
        assertThrows(ConflictException.class, () -> service.addRoom(hotel.id(), request));
    }

    private Hotel hotel(String name, Set<String> amenities, String rating) {
        return hotels.addHotel(new CreateHotelRequest(name, "Bengaluru", "Whitefield", "12 Lake Road",
                amenities, rating == null ? null : new BigDecimal(rating)));
    }

    private Room room(Hotel hotel, String number, int adults, int children, String price) {
        return rooms.save(new Room(UUID.randomUUID(), hotel.id(), number, adults, children, new BigDecimal(price)));
    }

    private HotelSearchCriteria criteria(LocalDate in, LocalDate out) {
        return new HotelSearchCriteria(null, null, in, out, 1, List.of(), null, null, null, null);
    }

    private CreateBookingRequest request(Room room, LocalDate in, LocalDate out, int adults, List<Integer> ages) {
        return new CreateBookingRequest(room.id(), in, out, adults, ages);
    }
}
