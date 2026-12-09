package com.example.hotelbooking.payment;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.ObjectMapper;

import com.example.hotelbooking.booking.Booking;
import com.example.hotelbooking.booking.BookingRepository;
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
class PaymentApiTest {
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

    @Autowired
    private BookingRepository bookingRepository;

    private final HttpClient client = HttpClient.newHttpClient();

    @ParameterizedTest
    @EnumSource(PaymentMethod.class)
    void recordsOutcomesAndRetrievesHistoryForEveryMethod(PaymentMethod method) throws Exception {
        Booking booking = booking();
        String prefix = method.name().toLowerCase(Locale.ROOT);
        var failed = post(body(booking.id(), method, prefix + "_fail"));
        assertEquals(201, failed.statusCode(), failed.body());
        assertEquals("FAILED", objectMapper.readTree(failed.body()).get("status").asString());
        assertFalse(bookingRepository.isAvailable(booking.roomId(), booking.stay()));

        var success = post(body(booking.id(), method, prefix + "_success"));
        assertEquals(201, success.statusCode(), success.body());
        var payment = objectMapper.readTree(success.body());
        assertEquals("COMPLETED", payment.get("status").asString());
        assertEquals(method.name(), payment.get("method").asString());
        assertEquals(0, payment.get("amount").decimalValue().compareTo(booking.totalPrice()));
        assertTrue(payment.get("reference").asString().startsWith("demo-"));
        assertFalse(success.body().contains("paymentToken"));
        assertFalse(success.body().contains(prefix + "_success"));
        assertEquals(success.body(), get("/payments/" + payment.get("id").asString()).body());
        assertEquals(409, post(body(booking.id(), method, prefix + "_success")).statusCode());

        var history = get("/payments?bookingId=" + booking.id());
        assertEquals(200, history.statusCode());
        assertEquals(2, objectMapper.readTree(history.body()).size());
    }

    @Test
    void validatesRequestsAndMissingResources() throws Exception {
        Booking booking = booking();
        for (String request : List.of("{}", "null", "{broken json",
                body(booking.id(), PaymentMethod.UPI, " "),
                body(booking.id(), PaymentMethod.UPI, "wallet_success"),
                body(booking.id(), PaymentMethod.UPI, "invalid"),
                body(booking.id(), PaymentMethod.UPI, "upi_success").replace("UPI", "CASH"),
                body(booking.id(), PaymentMethod.UPI, "upi_success").replace(booking.id().toString(), "invalid"))) {
            assertEquals(400, post(request).statusCode(), request);
        }
        assertEquals("[]", get("/payments?bookingId=" + booking.id()).body());
        assertEquals(404, post(body(UUID.randomUUID(), PaymentMethod.UPI, "upi_success")).statusCode());
        assertEquals(404, get("/payments/" + UUID.randomUUID()).statusCode());
        assertEquals(404, get("/payments?bookingId=" + UUID.randomUUID()).statusCode());
        assertEquals(400, get("/payments").statusCode());
    }

    @Test
    void usesBookingAmountEvenIfCallerSuppliesAnotherAmount() throws Exception {
        Booking booking = booking();
        String request = body(booking.id(), PaymentMethod.CARD, "card_success")
                .replace("}", ",\"amount\":0.01}");
        var response = post(request);
        assertEquals(201, response.statusCode(), response.body());
        assertEquals(0, objectMapper.readTree(response.body()).get("amount").decimalValue()
                .compareTo(booking.totalPrice()));
    }

    private Booking booking() {
        var hotel = hotelService.addHotel(new CreateHotelRequest("Payment Hotel", "PaymentCity-" + UUID.randomUUID(),
                "Central", "1 Main Road", null, null));
        var room = roomService.addRoom(hotel.id(), new CreateRoomRequest("101", 2, 1, new BigDecimal("1999.99")));
        LocalDate checkIn = LocalDate.now().plusDays(60);
        return bookingService.book(new CreateBookingRequest(room.id(), checkIn, checkIn.plusDays(3), 2, List.of(5)));
    }

    private String body(UUID bookingId, PaymentMethod method, String token) {
        return """
                {"bookingId":"%s","method":"%s","paymentToken":"%s"}
                """.formatted(bookingId, method, token);
    }

    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/payments"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
