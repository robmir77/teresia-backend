package it.teresia.api;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

@QuarkusTest
class OffersMapResourceTest {

    @Test
    void rejectsInvalidSearchParameters() {
        given()
                .queryParam("query", "latte")
                .queryParam("lat", 120)
                .queryParam("lon", 9.19)
        .when()
                .get("/api/v1/offers/map")
        .then()
                .statusCode(400)
                .body("code", equalTo("INVALID_SEARCH_PARAMETERS"))
                .body("requestId", notNullValue());
    }

    @Test
    void doesNotInventOffersWhenNoAuthorizedSourceIsConfigured() {
        given()
                .queryParam("query", "latte")
                .queryParam("lat", 45.4642)
                .queryParam("lon", 9.19)
        .when()
                .get("/api/v1/offers/map")
        .then()
                .statusCode(503)
                .body("code", equalTo("NO_AUTHORIZED_LIVE_SOURCES"))
                .body("requestId", notNullValue());
    }
}
