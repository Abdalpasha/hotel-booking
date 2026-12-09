package com.example.hotelbooking.room;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Repository;

import com.example.hotelbooking.common.exception.ConflictException;

@Repository
public class InMemoryRoomRepository implements RoomRepository {
    private final Map<UUID, Room> rooms = new ConcurrentHashMap<>();

    @Override
    public synchronized Room save(Room room) {
        boolean duplicate = rooms.values().stream().anyMatch(existing ->
                existing.hotelId().equals(room.hotelId())
                        && existing.number().equalsIgnoreCase(room.number())
                        && !existing.id().equals(room.id()));
        if (duplicate) {
            throw new ConflictException("Room number already exists in this hotel");
        }
        rooms.put(room.id(), room);
        return room;
    }

    @Override
    public Optional<Room> findById(UUID id) {
        return Optional.ofNullable(rooms.get(id));
    }

    @Override
    public List<Room> findByHotelId(UUID hotelId) {
        return rooms.values().stream().filter(room -> room.hotelId().equals(hotelId)).toList();
    }
}
