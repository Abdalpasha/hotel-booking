package com.example.hotelbooking.booking;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.example.hotelbooking.HotelBookingApplication;
import com.example.hotelbooking.hotel.HotelService;
import com.example.hotelbooking.hotel.dto.CreateHotelRequest;
import com.example.hotelbooking.room.Room;
import com.example.hotelbooking.room.RoomService;
import com.example.hotelbooking.room.dto.CreateRoomRequest;
import com.example.hotelbooking.support.MutableClock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@SpringBootTest(classes = {HotelBookingApplication.class, BookingHoldApiTest.ClockConfiguration.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "booking.hold-timeout-seconds=60")
class BookingHoldApiTest {
    @LocalServerPort
    private int port;

    @Autowired
    private MutableClock clock;

    @Autowired
    private HotelService hotels;

    @Autowired
    private RoomService rooms;

    @Autowired
    private ObjectMapper mapper;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void createsHoldAndConfirmsItOnlyAfterSuccessfulPayment() throws Exception {
        Fixture fixture = fixture();
        JsonNode booking = createHold(fixture);
        String id = booking.get("id").asString();
        assertEquals("PENDING_PAYMENT", booking.get("status").asString());
        assertEquals(clock.instant().plusSeconds(60), Instant.parse(booking.get("holdExpiresAt").asString()));

        var failure = post("/payments", paymentBody(id, "upi_fail"));
        assertEquals(201, failure.statusCode(), failure.body());
        assertEquals("FAILED", mapper.readTree(failure.body()).get("status").asString());
        var pending = mapper.readTree(get("/bookings/" + id).body());
        assertEquals("PENDING_PAYMENT", pending.get("status").asString());
        assertEquals(booking.get("holdExpiresAt"), pending.get("holdExpiresAt"));

        var success = post("/payments", paymentBody(id, "upi_success"));
        assertEquals(201, success.statusCode(), success.body());
        assertEquals("COMPLETED", mapper.readTree(success.body()).get("status").asString());
        assertEquals("CONFIRMED", mapper.readTree(get("/bookings/" + id).body()).get("status").asString());

        clock.advance(Duration.ofSeconds(61));
        assertEquals("CONFIRMED", mapper.readTree(get("/bookings/" + id).body()).get("status").asString());
        assertEquals("[]", get(fixture.search()).body());
    }

    @Test
    void expiryRestoresSearchAvailabilityAndRejectsLatePayment() throws Exception {
        Fixture fixture = fixture();
        JsonNode booking = createHold(fixture);
        String id = booking.get("id").asString();
        assertEquals("[]", get(fixture.search()).body());

        clock.advance(Duration.ofSeconds(60));

        var available = get(fixture.search());
        assertEquals(200, available.statusCode(), available.body());
        assertEquals(1, mapper.readTree(available.body()).size());
        assertEquals("EXPIRED", mapper.readTree(get("/bookings/" + id).body()).get("status").asString());
        assertEquals(409, post("/payments", paymentBody(id, "upi_success")).statusCode());
        assertEquals("[]", get("/payments?bookingId=" + id).body());
        assertEquals(409, post("/bookings/" + id + "/cancellation", "").statusCode());

        JsonNode replacement = createHold(fixture);
        assertNotEquals(id, replacement.get("id").asString());
        assertEquals("PENDING_PAYMENT", replacement.get("status").asString());
        assertEquals("[]", get(fixture.search()).body());
    }

    private JsonNode createHold(Fixture fixture) throws Exception {
        var response = post("/bookings", """
                {"roomId":"%s","checkIn":"%s","checkOut":"%s","adults":2,"childrenAges":[]}
                """.formatted(fixture.room().id(), fixture.checkIn(), fixture.checkOut()));
        assertEquals(201, response.statusCode(), response.body());
        return mapper.readTree(response.body());
    }

    private Fixture fixture() {
        String city = "HoldCity-" + UUID.randomUUID();
        var hotel = hotels.addHotel(new CreateHotelRequest("Hold Hotel", city, "Central", "1 Road", null, null));
        Room room = rooms.addRoom(hotel.id(), new CreateRoomRequest("101", 2, 0, new BigDecimal("1000.00")));
        LocalDate in = LocalDate.now().plusDays(30);
        String search = "/hotels/search?city=" + city + "&checkIn=" + in + "&checkOut=" + in.plusDays(2) + "&adults=2";
        return new Fixture(room, in, in.plusDays(2), search);
    }

    private String paymentBody(String id, String token) {
        return """
                {"bookingId":"%s","method":"UPI","paymentToken":"%s"}
                """.formatted(id, token);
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

    private record Fixture(Room room, LocalDate checkIn, LocalDate checkOut, String search) {
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        public MutableClock holdTestClock() {
            return new MutableClock(Instant.now());
        }
    }
}
