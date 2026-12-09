package com.example.hotelbooking.booking;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.room.Room;
import com.example.hotelbooking.room.RoomRepository;

@Service
public class BookingService {
    private final RoomRepository roomRepository;
    private final BookingRepository bookingRepository;
    private final Clock clock;
    private final Duration holdTimeout;

    public BookingService(RoomRepository roomRepository, BookingRepository bookingRepository, Clock clock,
                          @Value("${booking.hold-timeout-seconds:600}") long holdTimeoutSeconds) {
        if (holdTimeoutSeconds <= 0) {
            throw new IllegalArgumentException("Booking hold timeout must be positive");
        }
        this.roomRepository = roomRepository;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
        this.holdTimeout = Duration.ofSeconds(holdTimeoutSeconds);
    }

    public Booking book(CreateBookingRequest request) {
        StayDates stay = new StayDates(request.checkIn(), request.checkOut());
        GuestParty guests = new GuestParty(request.adults(), request.childrenAges());
        Room room = roomRepository.findById(request.roomId())
                .orElseThrow(() -> new ResourceNotFoundException("Room not found"));
        if (!room.canAccommodate(guests)) {
            throw new IllegalArgumentException("Guests exceed this room's adult or child capacity");
        }

        BigDecimal totalPrice = room.pricePerNight().multiply(BigDecimal.valueOf(stay.nights()));
        Booking booking = new Booking(UUID.randomUUID(), room.hotelId(), room.id(),
                stay, guests, room.pricePerNight(), totalPrice, BookingStatus.PENDING_PAYMENT,
                clock.instant().plus(holdTimeout), null);
        try {
            return bookingRepository.reserve(booking);
        } catch (ConflictException exception) {
            if (isPropertySoldOut(booking)) {
                throw new ConflictException("Property sold out for the selected dates");
            }
            throw new ConflictException("Selected room is no longer available for these dates. Please choose another room");
        }
    }

    public boolean isPropertySoldOut(Booking booking) {
        return roomRepository.findByHotelId(booking.hotelId()).stream()
                .noneMatch(room -> bookingRepository.isAvailable(room.id(), booking.stay()));
    }

    public Booking findBooking(UUID id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }
}
