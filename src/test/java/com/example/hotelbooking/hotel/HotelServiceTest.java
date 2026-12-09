package com.example.hotelbooking.hotel;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.hotelbooking.hotel.dto.CreateHotelRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotelServiceTest {
    @Test
    void createsHotelWithNormalizedTextAndAmenities() {
        HotelService service = new HotelService(new InMemoryHotelRepository());
        Hotel hotel = service.addHotel(new CreateHotelRequest(" Lake View ", " Bengaluru ",
                " Whitefield ", " 12 Lake Road ", Set.of(" wifi ", "WIFI", "pool"), new BigDecimal("4.5")));

        assertNotNull(hotel.id());
        assertEquals("Lake View", hotel.name());
        assertEquals("Bengaluru", hotel.city());
        assertEquals("Whitefield", hotel.locality());
        assertEquals("12 Lake Road", hotel.address());
        assertEquals(Set.of("WIFI", "POOL"), hotel.amenities());
        assertEquals(new BigDecimal("4.5"), hotel.rating());
        assertEquals(List.of(hotel), service.listHotels());
    }

    @Test
    void givesDifferentIdsToHotelsWithTheSameNameAndDefaultsMissingAmenities() {
        HotelService service = new HotelService(new InMemoryHotelRepository());
        var request = new CreateHotelRequest("Lake View", "Bengaluru", "Whitefield", "12 Lake Road", null, null);
        Hotel first = service.addHotel(request);
        Hotel second = service.addHotel(request);

        assertNotEquals(first.id(), second.id());
        assertEquals(Set.of(), first.amenities());
        assertEquals(2, service.listHotels().size());
    }

    @Test
    void combinesCityAndLocalityFiltersIgnoringCaseAndSurroundingWhitespace() {
        HotelService service = new HotelService(new InMemoryHotelRepository());
        Hotel lakeView = service.addHotel(new CreateHotelRequest(
                "Lake View", "Bengaluru", "Whitefield", "12 Lake Road", null, null));
        Hotel cityStay = service.addHotel(new CreateHotelRequest(
                "City Stay", "Bengaluru", "Indiranagar", "1 Main Road", null, null));
        service.addHotel(new CreateHotelRequest("Other City", "Hyderabad", "Whitefield", "2 Main Road", null, null));

        assertEquals(List.of(lakeView), service.searchHotels(" bengaluru ", " WHITEFIELD "));
        assertEquals(List.of(cityStay, lakeView), service.searchHotels("Bengaluru", null));
        assertEquals(2, service.searchHotels(null, "Whitefield").size());
        assertTrue(service.searchHotels("Hyderabad", "Indiranagar").isEmpty());
        assertTrue(service.searchHotels("Bengaluru", "White").isEmpty());
    }

    @Test
    void treatsMissingAndBlankFiltersAsUnrestricted() {
        HotelService service = new HotelService(new InMemoryHotelRepository());
        assertTrue(service.searchHotels(null, null).isEmpty());
        Hotel hotel = service.addHotel(new CreateHotelRequest(
                "Lake View", "Bengaluru", "Whitefield", "12 Lake Road", null, null));

        assertEquals(List.of(hotel), service.searchHotels(null, null));
        assertEquals(List.of(hotel), service.searchHotels(" ", ""));
        assertEquals(service.listHotels(), service.searchHotels(null, null));
    }
}
