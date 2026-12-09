package com.example.hotelbooking.hotel.dto;

import java.util.List;

public record HotelSearchResponse(HotelResponse hotel, List<AvailableRoomResponse> availableRooms) {
}
