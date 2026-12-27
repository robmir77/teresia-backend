package it.teresia.stores;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

@QuarkusTest
class StoreResourceTest {
    @Inject
    DataSource dataSource;

    private UUID sourceId;
    private UUID retailerId;
    private UUID storeId;

    @BeforeEach
    void insertCatalogFixture() throws Exception {
        sourceId = UUID.randomUUID();
        retailerId = UUID.randomUUID();
        storeId = UUID.randomUUID();
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement source = connection.prepareStatement("""
                    INSERT INTO catalog_sources
                    (id, name, owner_name, access_mode, rights_status, enabled, verified_at)
                    VALUES (?, 'Test catalog source', 'Teresia test fixture', 'MANUAL_VERIFIED',
                            'APPROVED', TRUE, NOW())
                    """)) {
                source.setObject(1, sourceId);
                source.executeUpdate();
            }
            try (PreparedStatement retailer = connection.prepareStatement("""
                    INSERT INTO retailers (id, brand_key, name, status)
                    VALUES (?, ?, 'Test Retailer', 'ACTIVE')
                    """)) {
                retailer.setObject(1, retailerId);
                retailer.setString(2, "test-" + retailerId);
                retailer.executeUpdate();
            }
            try (PreparedStatement store = connection.prepareStatement("""
                    INSERT INTO stores
                    (id, retailer_id, source_id, source_ref, name, address_line, municipality,
                     postal_code, province, region, country_code, latitude, longitude,
                     location_verified_at, status)
                    VALUES (?, ?, ?, ?, 'Test Store', 'Via Test 1', 'Milano',
                            '20100', 'MI', 'Lombardia', 'IT', 45.4642, 9.1900, NOW(), 'ACTIVE')
                    """)) {
                store.setObject(1, storeId);
                store.setObject(2, retailerId);
                store.setObject(3, sourceId);
                store.setString(4, "fixture-" + storeId);
                store.executeUpdate();
            }
        }
    }

    @AfterEach
    void removeCatalogFixture() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement store = connection.prepareStatement("DELETE FROM stores WHERE id = ?")) {
                store.setObject(1, storeId);
                store.executeUpdate();
            }
            try (PreparedStatement retailer = connection.prepareStatement("DELETE FROM retailers WHERE id = ?")) {
                retailer.setObject(1, retailerId);
                retailer.executeUpdate();
            }
            try (PreparedStatement source = connection.prepareStatement("DELETE FROM catalog_sources WHERE id = ?")) {
                source.setObject(1, sourceId);
                source.executeUpdate();
            }
        }
    }

    @Test
    void nearbyReturnsOnlyAuthorizedActiveStoresWithStraightLineDistance() {
        given()
                .queryParam("lat", 45.4642)
                .queryParam("lon", 9.1900)
                .queryParam("radiusKm", 2)
                .when()
                .get("/api/v1/stores/nearby")
                .then()
                .statusCode(200)
                .body("items", hasSize(1))
                .body("items[0].id", equalTo(storeId.toString()))
                .body("items[0].retailerId", equalTo(retailerId.toString()))
                .body("items[0].distanceType", equalTo("straight_line"))
                .body("items[0].distanceMeters", equalTo(0))
                .body("items[0].locationVerifiedAt", notNullValue());
    }

    @Test
    void detailReturnsStoreIdentityAndAddress() {
        given()
                .when()
                .get("/api/v1/stores/{id}", storeId)
                .then()
                .statusCode(200)
                .body("store.id", equalTo(storeId.toString()))
                .body("store.address", equalTo("Via Test 1"))
                .body("store.countryCode", equalTo("IT"));
    }

    @Test
    void nearbyAndDetailUseAuthorizedRetailerLogoWhenStoreImageIsMissing() throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE retailers
                     SET logo_url = 'https://cdn.example.test/retailer-logo.png',
                         logo_rights_reference = 'test-license',
                         logo_rights_status = 'VERIFIED'
                     WHERE id = ?
                     """)) {
            statement.setObject(1, retailerId);
            statement.executeUpdate();
        }

        given()
                .queryParam("lat", 45.4642)
                .queryParam("lon", 9.1900)
                .queryParam("radiusKm", 2)
                .when()
                .get("/api/v1/stores/nearby")
                .then()
                .statusCode(200)
                .body("items[0].imageUrl", equalTo("https://cdn.example.test/retailer-logo.png"));

        given()
                .when()
                .get("/api/v1/stores/{id}", storeId)
                .then()
                .statusCode(200)
                .body("store.imageUrl", equalTo("https://cdn.example.test/retailer-logo.png"));
    }

    @Test
    void nearbyExcludesStoresFromUnapprovedSources() throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE catalog_sources SET rights_status = 'REJECTED' WHERE id = ?")) {
            statement.setObject(1, sourceId);
            statement.executeUpdate();
        }

        given()
                .queryParam("lat", 45.4642)
                .queryParam("lon", 9.1900)
                .queryParam("radiusKm", 2)
                .when()
                .get("/api/v1/stores/nearby")
                .then()
                .statusCode(200)
                .body("items", hasSize(0));
    }

    @Test
    void invalidCoordinatesAreRejected() {
        given()
                .queryParam("lat", 120)
                .queryParam("lon", 9.19)
                .when()
                .get("/api/v1/stores/nearby")
                .then()
                .statusCode(400)
                .body("code", equalTo("INVALID_COORDINATES"));
    }
}
