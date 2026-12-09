package com.example.hotelbooking.booking;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.hotelbooking.booking.dto.BookingResponse;
import com.example.hotelbooking.booking.dto.CreateBookingRequest;

@RestController
@RequestMapping("/bookings")
public class BookingController {
    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse book(@Valid @RequestBody CreateBookingRequest request) {
        return response(bookingService.book(request));
    }

    @GetMapping("/{id}")
    public BookingResponse findBooking(@PathVariable UUID id) {
        return response(bookingService.findBooking(id));
    }

    private BookingResponse response(Booking booking) {
        return BookingResponse.from(booking, bookingService.isPropertySoldOut(booking));
    }
}
