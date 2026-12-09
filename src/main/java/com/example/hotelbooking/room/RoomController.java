package com.example.hotelbooking.room;

import java.util.List;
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

import com.example.hotelbooking.room.dto.CreateRoomRequest;
import com.example.hotelbooking.room.dto.RoomResponse;

@RestController
@RequestMapping("/hotels/{hotelId}/rooms")
public class RoomController {
    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse addRoom(@PathVariable UUID hotelId, @Valid @RequestBody CreateRoomRequest request) {
        return RoomResponse.from(roomService.addRoom(hotelId, request));
    }

    @GetMapping
    public List<RoomResponse> listRooms(@PathVariable UUID hotelId) {
        return roomService.listRooms(hotelId).stream().map(RoomResponse::from).toList();
    }
}
