package com.example.hotelbooking.room;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoomRepository {
    Room save(Room room);

    Optional<Room> findById(UUID id);

    List<Room> findByHotelId(UUID hotelId);
}
