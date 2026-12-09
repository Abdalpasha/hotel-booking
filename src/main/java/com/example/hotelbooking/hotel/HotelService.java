package com.example.hotelbooking.hotel;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.example.hotelbooking.hotel.dto.CreateHotelRequest;

@Service
public class HotelService {
    private final HotelRepository hotelRepository;

    public HotelService(HotelRepository hotelRepository) {
        this.hotelRepository = hotelRepository;
    }

    public Hotel addHotel(CreateHotelRequest request) {
        Hotel hotel = new Hotel(
                UUID.randomUUID(),
                request.name().strip(),
                request.city().strip(),
                request.locality().strip(),
                request.address().strip(),
                request.amenities() == null ? Set.of() : request.amenities().stream()
                        .map(value -> value.strip().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toUnmodifiableSet()),
                request.rating()
        );
        return hotelRepository.save(hotel);
    }

    public List<Hotel> listHotels() {
        return searchHotels(null, null);
    }

    public List<Hotel> searchHotels(String city, String locality) {
        return hotelRepository.findAll().stream()
                .filter(hotel -> matches(hotel.city(), city))
                .filter(hotel -> matches(hotel.locality(), locality))
                .sorted(Comparator.comparing(Hotel::name).thenComparing(Hotel::id))
                .toList();
    }

    private boolean matches(String value, String filter) {
        return filter == null || filter.isBlank() || value.equalsIgnoreCase(filter.strip());
    }
}
