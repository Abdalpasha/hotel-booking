package com.example.hotelbooking.room;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.example.hotelbooking.common.exception.ConflictException;
import com.example.hotelbooking.common.exception.ResourceNotFoundException;
import com.example.hotelbooking.hotel.Hotel;
import com.example.hotelbooking.hotel.InMemoryHotelRepository;
import com.example.hotelbooking.room.dto.CreateRoomRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomServiceTest {
    private final InMemoryHotelRepository hotels = new InMemoryHotelRepository();
    private final InMemoryRoomRepository rooms = new InMemoryRoomRepository();
    private final RoomService service = new RoomService(hotels, rooms);

    @Test
    void addsRoomWithGeneratedIdHotelOwnershipAndNormalizedDetails() {
        Hotel hotel = hotel("Lake View");
        Room room = service.addRoom(hotel.id(), new CreateRoomRequest("  101  ", 2, 1, new BigDecimal("1500")));

        assertNotNull(room.id());
        assertEquals(hotel.id(), room.hotelId());
        assertEquals("101", room.number());
        assertEquals(2, room.maxAdults());
        assertEquals(1, room.maxChildren());
        assertEquals(new BigDecimal("1500.00"), room.pricePerNight());
        assertEquals(List.of(room), service.listRooms(hotel.id()));
    }

    @Test
    void rejectsDuplicateRoomNumbersIgnoringCaseAndSurroundingWhitespace() {
        Hotel hotel = hotel("Lake View");
        Room original = service.addRoom(hotel.id(), request("Suite-A"));

        assertThrows(ConflictException.class, () -> service.addRoom(hotel.id(), request(" suite-a ")));
        assertEquals(List.of(original), service.listRooms(hotel.id()));
    }

    @Test
    void permitsSameRoomNumberInDifferentHotels() {
        Hotel first = hotel("Lake View");
        Hotel second = hotel("City Stay");
        Room firstRoom = service.addRoom(first.id(), request("101"));
        Room secondRoom = service.addRoom(second.id(), request("101"));

        assertNotEquals(firstRoom.id(), secondRoom.id());
        assertEquals(List.of(firstRoom), service.listRooms(first.id()));
        assertEquals(List.of(secondRoom), service.listRooms(second.id()));
    }

    @Test
    void listsOnlyRequestedHotelsRoomsInRoomNumberOrder() {
        Hotel first = hotel("Lake View");
        Hotel second = hotel("City Stay");
        Room later = service.addRoom(first.id(), request("202"));
        Room earlier = service.addRoom(first.id(), request("101"));
        service.addRoom(second.id(), request("001"));

        assertEquals(List.of(earlier, later), service.listRooms(first.id()));
    }

    @Test
    void returnsEmptyListForExistingHotelWithoutRooms() {
        assertTrue(service.listRooms(hotel("Empty Hotel").id()).isEmpty());
    }

    @Test
    void rejectsMissingHotelWithoutCreatingAnOrphanRoom() {
        UUID unknown = UUID.randomUUID();
        assertThrows(ResourceNotFoundException.class, () -> service.addRoom(unknown, request("101")));
        assertThrows(ResourceNotFoundException.class, () -> service.listRooms(unknown));
        assertTrue(rooms.findByHotelId(unknown).isEmpty());
    }

    private Hotel hotel(String name) {
        return hotels.save(new Hotel(UUID.randomUUID(), name, "Bengaluru", "Whitefield", "1 Main Road", Set.of(), null));
    }

    private CreateRoomRequest request(String number) {
        return new CreateRoomRequest(number, 2, 1, new BigDecimal("1500.00"));
    }
}
