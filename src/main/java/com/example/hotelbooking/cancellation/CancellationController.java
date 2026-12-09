package com.example.hotelbooking.cancellation;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.hotelbooking.cancellation.dto.CancellationResponse;

@RestController
@RequestMapping("/bookings/{bookingId}/cancellation")
public class CancellationController {
    private final CancellationService cancellationService;

    public CancellationController(CancellationService cancellationService) {
        this.cancellationService = cancellationService;
    }

    @PostMapping
    public CancellationResponse cancel(@PathVariable UUID bookingId) {
        return CancellationResponse.from(cancellationService.cancel(bookingId));
    }

    @GetMapping
    public CancellationResponse findCancellation(@PathVariable UUID bookingId) {
        return CancellationResponse.from(cancellationService.findCancellation(bookingId));
    }
}
