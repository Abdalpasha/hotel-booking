package com.example.hotelbooking.hotel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HotelRepository {
    Hotel save(Hotel hotel);

    List<Hotel> findAll();

    Optional<Hotel> findById(UUID id);
}
