package com.example.hotelbooking.hotel.dto;

import java.math.BigDecimal;
import java.util.Set;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateHotelRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String locality,
        @NotBlank @Size(max = 500) String address,
        @Size(max = 30) Set<@NotBlank @Size(max = 50) String> amenities,
        @DecimalMin("0.0") @DecimalMax("5.0") BigDecimal rating
) {
}
