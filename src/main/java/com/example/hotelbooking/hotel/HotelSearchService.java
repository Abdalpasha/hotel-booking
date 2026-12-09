package com.example.hotelbooking.hotel;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.example.hotelbooking.booking.BookingRepository;
import com.example.hotelbooking.common.GuestParty;
import com.example.hotelbooking.common.StayDates;
import com.example.hotelbooking.hotel.dto.AvailableRoomResponse;
import com.example.hotelbooking.hotel.dto.HotelResponse;
import com.example.hotelbooking.hotel.dto.HotelSearchCriteria;
import com.example.hotelbooking.hotel.dto.HotelSearchResponse;
import com.example.hotelbooking.room.Room;
import com.example.hotelbooking.room.RoomRepository;

@Service
public class HotelSearchService {
    private final HotelService hotelService;
    private final RoomRepository roomRepository;
    private final BookingRepository bookingRepository;

    public HotelSearchService(HotelService hotelService, RoomRepository roomRepository,
                              BookingRepository bookingRepository) {
        this.hotelService = hotelService;
        this.roomRepository = roomRepository;
        this.bookingRepository = bookingRepository;
    }

    public List<HotelSearchResponse> search(HotelSearchCriteria criteria) {
        StayDates stay = criteria.stay();
        GuestParty guests = criteria.guests();
        Set<String> amenities = criteria.requestedAmenities();
        if (criteria.minPrice() != null && criteria.maxPrice() != null
                && criteria.minPrice().compareTo(criteria.maxPrice()) > 0) {
            throw new IllegalArgumentException("Minimum price cannot exceed maximum price");
        }

        return hotelService.searchHotels(criteria.city(), criteria.locality()).stream()
                .filter(hotel -> hotel.amenities().containsAll(amenities))
                .filter(hotel -> criteria.minRating() == null || hotel.rating() != null
                        && hotel.rating().compareTo(criteria.minRating()) >= 0)
                .map(hotel -> new HotelSearchResponse(HotelResponse.from(hotel),
                        availableRooms(hotel, criteria, stay, guests)))
                .filter(result -> !result.availableRooms().isEmpty())
                .toList();
    }

    private List<AvailableRoomResponse> availableRooms(Hotel hotel, HotelSearchCriteria criteria,
                                                       StayDates stay, GuestParty guests) {
        return roomRepository.findByHotelId(hotel.id()).stream()
                .filter(room -> room.canAccommodate(guests))
                .filter(room -> criteria.minPrice() == null
                        || room.pricePerNight().compareTo(criteria.minPrice()) >= 0)
                .filter(room -> criteria.maxPrice() == null
                        || room.pricePerNight().compareTo(criteria.maxPrice()) <= 0)
                .filter(room -> bookingRepository.isAvailable(room.id(), stay))
                .sorted(Comparator.comparing(Room::pricePerNight).thenComparing(Room::id))
                .map(room -> AvailableRoomResponse.from(room, stay.nights()))
                .toList();
    }
}
