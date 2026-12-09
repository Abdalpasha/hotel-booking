package com.example.hotelbooking.hotel.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;

public record HotelSearchCriteria(
        @Size(max = 100) String city,
        @Size(max = 100) String locality,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
        @Min(1) @Max(20) Integer adults,
        @Size(max = 20) List<@NotNull @Min(0) @Max(120) Integer> childrenAges,
        @DecimalMin("0.0") @Digits(integer = 9, fraction = 2) BigDecimal minPrice,
        @DecimalMin("0.0") @Digits(integer = 9, fraction = 2) BigDecimal maxPrice,
        @Size(max = 30) Set<@NotBlank @Size(max = 50) String> amenities,
        @DecimalMin("0.0") @DecimalMax("5.0") BigDecimal minRating
) {
    public StayDates stay() {
        return new StayDates(checkIn, checkOut);
    }

    public GuestParty guests() {
        return new GuestParty(adults == null ? 1 : adults, childrenAges);
    }

    public Set<String> requestedAmenities() {
        return amenities == null ? Set.of() : amenities.stream()
                .map(value -> value.strip().toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }
}
