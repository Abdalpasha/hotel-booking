package com.example.hotelbooking.hotel;

import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.dto.HotelResponse;
import com.example.hotelbooking.hotel.dto.HotelSearchCriteria;
import com.example.hotelbooking.hotel.dto.HotelSearchResponse;

@RestController
@RequestMapping("/hotels")
public class HotelController {
    private static final Set<String> SUPPORTED_FILTERS = Set.of(
            "city", "locality", "checkIn", "checkOut", "adults", "childrenAges",
            "minPrice", "maxPrice", "amenities", "minRating");

    private final HotelService hotelService;
    private final HotelSearchService hotelSearchService;

    public HotelController(HotelService hotelService, HotelSearchService hotelSearchService) {
        this.hotelService = hotelService;
        this.hotelSearchService = hotelSearchService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HotelResponse addHotel(@Valid @RequestBody CreateHotelRequest request) {
        return HotelResponse.from(hotelService.addHotel(request));
    }

    @GetMapping
    public List<HotelResponse> listHotels() {
        return hotelService.listHotels().stream()
                .map(HotelResponse::from)
                .toList();
    }

    @GetMapping("/search")
    public List<HotelSearchResponse> searchHotels(@Valid @ModelAttribute HotelSearchCriteria criteria,
                                                  @RequestParam Map<String, String> filters) {
        for (String filter : filters.keySet()) {
            if (!SUPPORTED_FILTERS.contains(filter)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported filter: " + filter);
            }
        }

        return hotelSearchService.search(criteria);
    }
}
