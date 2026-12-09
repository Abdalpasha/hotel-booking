package com.example.hotelbooking.hotel;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Repository;

@Repository
public class InMemoryHotelRepository implements HotelRepository {
    private final Map<UUID, Hotel> hotels = new ConcurrentHashMap<>();

    @Override
    public Hotel save(Hotel hotel) {
        hotels.put(hotel.id(), hotel);
        return hotel;
    }

    @Override
    public List<Hotel> findAll() {
        return List.copyOf(hotels.values());
    }

    @Override
    public Optional<Hotel> findById(UUID id) {
        return Optional.ofNullable(hotels.get(id));
    }
}
