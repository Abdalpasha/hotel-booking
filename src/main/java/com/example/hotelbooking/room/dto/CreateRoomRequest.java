package com.example.hotelbooking.room.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateRoomRequest(
        @NotBlank @Size(max = 30) String number,
        @Positive int maxAdults,
        @PositiveOrZero int maxChildren,
        @NotNull @DecimalMin("0.01") @Digits(integer = 9, fraction = 2) BigDecimal pricePerNight
) {
}
