package com.example.hotelbooking.hotel;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HotelApiTest {
    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void addsHotelsAndListsTheirDetails() throws Exception {
        int initialCount = objectMapper.readTree(get("/hotels").body()).size();

        String body = """
                {
                  "name": "  Lake View Hotel  ",
                  "city": "Bengaluru",
                  "locality": "Whitefield",
                  "address": "12 Lake Road"
                }
                """;
        var created = post(body);
        assertEquals(201, created.statusCode());
        var hotel = objectMapper.readTree(created.body());
        UUID.fromString(hotel.get("id").asString());
        assertEquals("Lake View Hotel", hotel.get("name").asString());
        assertEquals("Bengaluru", hotel.get("city").asString());
        assertEquals("Whitefield", hotel.get("locality").asString());
        assertEquals("12 Lake Road", hotel.get("address").asString());

        var second = post(body);
        assertEquals(201, second.statusCode());
        var secondHotel = objectMapper.readTree(second.body());
        assertNotEquals(hotel.get("id"), secondHotel.get("id"));

        var listed = get("/hotels");
        assertEquals(200, listed.statusCode());
        var hotels = objectMapper.readTree(listed.body());
        assertEquals(initialCount + 2, hotels.size());
        assertTrue(hotels.toString().contains(hotel.get("id").asString()));
        assertTrue(hotels.toString().contains(secondHotel.get("id").asString()));
    }

    @Test
    void rejectsInvalidRequestsWithoutSavingHotels() throws Exception {
        String before = get("/hotels").body();
        List<String> invalidBodies = List.of(
                "{}",
                "null",
                "{broken json",
                """
                {"name":" ","city":"Bengaluru","locality":"Whitefield","address":"12 Lake Road"}
                """,
                """
                {"name":"Hotel","city":null,"locality":"Whitefield","address":"12 Lake Road"}
                """,
                """
                {"name":"Hotel","city":"Bengaluru","locality":" ","address":"12 Lake Road"}
                """,
                """
                {"name":"Hotel","city":"Bengaluru","locality":"Whitefield","address":""}
                """,
                """
                {"name":"%s","city":"Bengaluru","locality":"Whitefield","address":"12 Lake Road"}
                """.formatted("a".repeat(151))
        );

        for (String body : invalidBodies) {
            assertEquals(400, post(body).statusCode(), body);
        }
        assertEquals(before, get("/hotels").body());
    }

    @Test
    void exposesSearchAndRejectsUnsupportedFilters() throws Exception {
        String dates = "checkIn=2099-01-10&checkOut=2099-01-12";
        assertEquals(400, get("/hotels/search").statusCode());
        var response = get("/hotels/search?" + dates);
        assertEquals(200, response.statusCode());
        assertTrue(objectMapper.readTree(response.body()).isArray());

        var noMatches = get("/hotels/search?" + dates + "&city=UnknownCity&locality=UnknownLocality");
        assertEquals(200, noMatches.statusCode());
        assertEquals("[]", noMatches.body());

        assertEquals(400, get("/hotels/search?checkIn=2026-12-20").statusCode());
        assertEquals(400, get("/hotels/search?" + dates + "&unknownFilter=value").statusCode());
    }

    @Test
    void searchesRoomsThenRemovesBookedInventoryForTheExactDates() throws Exception {
        String city = "TestCity-" + UUID.randomUUID();
        var created = post("""
                {"name":"Family Hotel","city":"%s","locality":"Central","address":"1 Main Road",
                 "amenities":[" wifi ","POOL"],"rating":4.5}
                """.formatted(city));
        assertEquals(201, created.statusCode());
        String hotelId = objectMapper.readTree(created.body()).get("id").asString();
        var addedRoom = post("/hotels/" + hotelId + "/rooms", """
                {"number":"101","maxAdults":2,"maxChildren":2,"pricePerNight":2500.10}
                """);
        assertEquals(201, addedRoom.statusCode());
        String roomId = objectMapper.readTree(addedRoom.body()).get("id").asString();
        assertEquals(1, objectMapper.readTree(get("/hotels/" + hotelId + "/rooms").body()).size());

        String query = "/hotels/search?city=" + city
                + "&checkIn=2099-02-10&checkOut=2099-02-13&adults=2&childrenAges=5,17"
                + "&minPrice=2500.10&maxPrice=2500.10&minRating=4.5&amenities=wifi,pool";
        var search = get(query);
        assertEquals(200, search.statusCode(), search.body());
        var results = objectMapper.readTree(search.body());
        assertEquals(1, results.size());
        assertEquals(hotelId, results.get(0).get("hotel").get("id").asString());
        var offer = results.get(0).get("availableRooms").get(0);
        assertEquals(roomId, offer.get("id").asString());
        assertEquals(0, offer.get("totalPrice").decimalValue().compareTo(new BigDecimal("7500.30")));

        var repeated = get(query.replace("childrenAges=5,17", "childrenAges=5&childrenAges=17")
                .replace("amenities=wifi,pool", "amenities=wifi&amenities=pool"));
        assertEquals(200, repeated.statusCode(), repeated.body());
        assertEquals(1, objectMapper.readTree(repeated.body()).size());

        String bookingBody = """
                {"roomId":"%s","checkIn":"2099-02-10","checkOut":"2099-02-13",
                 "adults":2,"childrenAges":[5,17]}
                """.formatted(roomId);
        var booking = post("/bookings", bookingBody);
        assertEquals(201, booking.statusCode(), booking.body());
        var booked = objectMapper.readTree(booking.body());
        assertTrue(booked.get("propertySoldOut").asBoolean());
        assertEquals("Property sold out for the selected dates", booked.get("warning").asString());
        assertEquals(0, booked.get("totalPrice").decimalValue().compareTo(new BigDecimal("7500.30")));
        assertEquals(200, get("/bookings/" + booked.get("id").asString()).statusCode());
        var conflict = post("/bookings", bookingBody);
        assertEquals(409, conflict.statusCode());
        assertEquals("Property sold out for the selected dates",
                objectMapper.readTree(conflict.body()).get("detail").asString());
        assertEquals("[]", get(query).body());
        assertEquals(1, objectMapper.readTree(get("/hotels/" + hotelId + "/rooms").body()).size());
        assertTrue(get("/hotels").body().contains(hotelId));

        var nextStay = get(query.replace("checkIn=2099-02-10", "checkIn=2099-02-13")
                .replace("checkOut=2099-02-13", "checkOut=2099-02-15"));
        assertEquals(200, nextStay.statusCode());
        assertEquals(1, objectMapper.readTree(nextStay.body()).size());
    }

    @Test
    void rejectsInvalidSearchValues() throws Exception {
        String query = "/hotels/search?checkIn=2099-03-10&checkOut=2099-03-12";
        List<String> invalidQueries = List.of(
                "/hotels/search?checkIn=2099-03-10",
                "/hotels/search?checkIn=2099-03-10&checkOut=2099-03-10",
                "/hotels/search?checkIn=2099-03-12&checkOut=2099-03-10",
                "/hotels/search?checkIn=2000-01-01&checkOut=2099-03-10",
                "/hotels/search?checkIn=invalid&checkOut=2099-03-10",
                query + "&adults=0",
                query + "&adults=abc",
                query + "&childrenAges=-1",
                query + "&childrenAges=121",
                query + "&childrenAges=abc",
                query + "&minRating=5.1",
                query + "&minRating=-1",
                query + "&minPrice=-1",
                query + "&minPrice=200&maxPrice=100",
                query + "&maxPrice=abc",
                query + "&maxPrice=10.001",
                query + "&amenities=%20",
                query + "&unrecognized=true"
        );
        for (String invalid : invalidQueries) {
            assertEquals(400, get(invalid).statusCode(), invalid);
        }
    }

    @Test
    void validatesRoomAndBookingRequestsAndMissingResources() throws Exception {
        var hotel = post("""
                {"name":"Validation Hotel","city":"TestCity","locality":"Central","address":"1 Main Road"}
                """);
        String hotelId = objectMapper.readTree(hotel.body()).get("id").asString();
        String path = "/hotels/" + hotelId + "/rooms";
        for (String body : List.of("{}",
                "{\"number\":\"101\",\"maxAdults\":0,\"maxChildren\":0,\"pricePerNight\":1000}",
                "{\"number\":\"101\",\"maxAdults\":2,\"maxChildren\":-1,\"pricePerNight\":1000}",
                "{\"number\":\"101\",\"maxAdults\":2,\"maxChildren\":0,\"pricePerNight\":0}",
                "{\"number\":\"101\",\"maxAdults\":2,\"maxChildren\":0,\"pricePerNight\":10.001}")) {
            assertEquals(400, post(path, body).statusCode(), body);
        }
        String validRoom = """
                {"number":"101","maxAdults":2,"maxChildren":0,"pricePerNight":1000}
                """;
        var room = post(path, validRoom);
        assertEquals(201, room.statusCode());
        assertEquals(409, post(path, validRoom).statusCode());
        assertEquals(404, post("/hotels/" + UUID.randomUUID() + "/rooms", validRoom).statusCode());
        assertEquals(404, get("/hotels/" + UUID.randomUUID() + "/rooms").statusCode());

        String roomId = objectMapper.readTree(room.body()).get("id").asString();
        String tooManyGuests = """
                {"roomId":"%s","checkIn":"2099-04-10","checkOut":"2099-04-12",
                 "adults":2,"childrenAges":[5]}
                """.formatted(roomId);
        assertEquals(400, post("/bookings", tooManyGuests).statusCode());
        assertEquals(404, post("/bookings", tooManyGuests.replace(roomId, UUID.randomUUID().toString())).statusCode());
        assertEquals(400, post("/bookings", "{}").statusCode());
        assertEquals(404, get("/bookings/" + UUID.randomUUID()).statusCode());
        assertEquals(200, get("/hotels/search?city=TestCity&checkIn=2099-04-10&checkOut=2099-04-12").statusCode());
    }

    @Test
    void validatesOptionalHotelMetadata() throws Exception {
        String hotel = """
                {"name":"Hotel","city":"City","locality":"Locality","address":"Address",
                 "amenities":["WIFI"],"rating":5.1}
                """;
        assertEquals(400, post(hotel).statusCode());
        assertEquals(400, post(hotel.replace("5.1", "-1")).statusCode());
        assertEquals(400, post(hotel.replace("5.1", "4").replace("WIFI", " ")).statusCode());
    }

    @Test
    void keepsHealthEndpointWorking() throws Exception {
        var response = get("/health");
        assertEquals(200, response.statusCode());
        assertEquals("UP", objectMapper.readTree(response.body()).get("status").asString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String body) throws Exception {
        return post("/hotels", body);
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
