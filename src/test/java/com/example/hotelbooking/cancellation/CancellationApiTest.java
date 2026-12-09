package com.example.hotelbooking.cancellation;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.ObjectMapper;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingService;
import com.example.hotelbooking.booking.dto.CreateBookingRequest;
import com.example.hotelbooking.hotel.HotelService;
import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.room.RoomService;
import com.example.hotelbooking.room.dto.CreateRoomRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CancellationApiTest {
    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HotelService hotelService;

    @Autowired
    private RoomService roomService;

    @Autowired
    private BookingService bookingService;

    private final HttpClient client = HttpClient.newHttpClient();

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cancelsBookingAndMakesItsRoomAndHotelSearchableAgain(boolean paid) throws Exception {
        Booking booking = booking(LocalDate.now().plusDays(30));
        String paymentBody = """
                {"bookingId":"%s","method":"UPI","paymentToken":"upi_success"}
                """.formatted(booking.id());
        if (paid) {
            assertEquals(201, post("/payments", paymentBody).statusCode());
        }
        String city = hotelService.listHotels().stream().filter(h -> h.id().equals(booking.hotelId()))
                .findFirst().orElseThrow().city();
        String search = "/hotels/search?city=" + city + "&checkIn=" + booking.stay().checkIn()
                + "&checkOut=" + booking.stay().checkOut() + "&adults=2";
        assertEquals("[]", get(search).body());
        assertTrue(objectMapper.readTree(get("/bookings/" + booking.id()).body()).get("propertySoldOut").asBoolean());

        String path = "/bookings/" + booking.id() + "/cancellation";
        var response = post(path, "");
        assertEquals(200, response.statusCode(), response.body());
        var cancellation = objectMapper.readTree(response.body());
        assertEquals("CANCELLED", cancellation.get("status").asString());
        assertEquals(0, cancellation.get("cancellationFee").decimalValue()
                .compareTo(new BigDecimal(paid ? "200.00" : "0.00")));
        assertEquals(0, cancellation.get("refundAmount").decimalValue()
                .compareTo(new BigDecimal(paid ? "1800.00" : "0.00")));
        assertEquals(0, cancellation.get("amountDue").decimalValue()
                .compareTo(new BigDecimal("0.00")));
        assertEquals(response.body(), post(path, "").body());
        assertEquals(response.body(), get(path).body());

        var updatedBooking = objectMapper.readTree(get("/bookings/" + booking.id()).body());
        assertEquals("CANCELLED", updatedBooking.get("status").asString());
        assertFalse(updatedBooking.get("propertySoldOut").asBoolean());
        var available = objectMapper.readTree(get(search).body());
        assertEquals(1, available.size());
        assertEquals(booking.hotelId().toString(), available.get(0).get("hotel").get("id").asString());
        assertEquals(booking.roomId().toString(), available.get(0).get("availableRooms").get(0).get("id").asString());
        assertEquals(409, post("/payments", paymentBody).statusCode());
        assertEquals(paid ? 1 : 0, objectMapper.readTree(get("/payments?bookingId=" + booking.id()).body()).size());

        var replacement = post("/bookings", """
                {"roomId":"%s","checkIn":"%s","checkOut":"%s","adults":2,"childrenAges":[]}
                """.formatted(booking.roomId(), booking.stay().checkIn(), booking.stay().checkOut()));
        assertEquals(201, replacement.statusCode(), replacement.body());
        assertEquals(response.body(), post(path, "").body());
        assertEquals("[]", get(search).body());
    }

    @Test
    void rejectsCancellationOnCheckInDateWithoutReleasingRoom() throws Exception {
        Booking booking = booking(LocalDate.now());
        String path = "/bookings/" + booking.id();
        assertEquals(409, post(path + "/cancellation", "").statusCode());
        assertEquals("PENDING_PAYMENT", objectMapper.readTree(get(path).body()).get("status").asString());
        assertTrue(bookingService.isPropertySoldOut(booking));
        assertEquals(404, get(path + "/cancellation").statusCode());
    }

    @Test
    void returnsNotFoundForUnknownBookingsOrMissingCancellation() throws Exception {
        Booking booking = booking(LocalDate.now().plusDays(30));
        assertEquals(404, get("/bookings/" + booking.id() + "/cancellation").statusCode());
        String unknown = "/bookings/" + UUID.randomUUID() + "/cancellation";
        assertEquals(404, post(unknown, "").statusCode());
        assertEquals(404, get(unknown).statusCode());
        assertEquals(400, post("/bookings/invalid/cancellation", "").statusCode());
    }

    private Booking booking(LocalDate checkIn) {
        var hotel = hotelService.addHotel(new CreateHotelRequest("Cancellation Hotel", "CancelCity-" + UUID.randomUUID(),
                "Central", "1 Main Road", null, null));
        var room = roomService.addRoom(hotel.id(), new CreateRoomRequest("101", 2, 1, new BigDecimal("1000.00")));
        return bookingService.book(new CreateBookingRequest(room.id(), checkIn, checkIn.plusDays(2), 2, List.of()));
    }

    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
