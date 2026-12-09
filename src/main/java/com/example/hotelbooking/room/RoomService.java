package com.example.hotelbooking.room;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.hotel.HotelRepository;
import com.example.hotelbooking.room.dto.CreateRoomRequest;

@Service
public class RoomService {
    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;

    public RoomService(HotelRepository hotelRepository, RoomRepository roomRepository) {
        this.hotelRepository = hotelRepository;
        this.roomRepository = roomRepository;
    }

    public Room addRoom(UUID hotelId, CreateRoomRequest request) {
        requireHotel(hotelId);
        return roomRepository.save(new Room(UUID.randomUUID(), hotelId, request.number().strip(),
                request.maxAdults(), request.maxChildren(), request.pricePerNight().setScale(2)));
    }

    public List<Room> listRooms(UUID hotelId) {
        requireHotel(hotelId);
        return roomRepository.findByHotelId(hotelId).stream()
                .sorted(Comparator.comparing(Room::number).thenComparing(Room::id)).toList();
    }

    private void requireHotel(UUID hotelId) {
        hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel not found"));
    }
}
