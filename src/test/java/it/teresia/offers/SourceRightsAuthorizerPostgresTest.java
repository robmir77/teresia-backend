package it.teresia.offers;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class SourceRightsAuthorizerPostgresTest {
    private static final String SOURCE_KEY = "it-test-aldi";
    private static final String RETAILER_KEY = "it-test-aldi-retailer";

    @Inject AgroalDataSource dataSource;
    @Inject SourceRightsAuthorizer authorizer;

    private UUID sourceId;
    private UUID retailerId;

    @AfterEach
    void cleanUp() throws Exception {
        if (sourceId == null || retailerId == null) return;
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM source_data_rights WHERE source_id = ?")) {
                statement.setObject(1, sourceId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM catalog_sources WHERE id = ?")) {
                statement.setObject(1, sourceId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM retailers WHERE id = ?")) {
                statement.setObject(1, retailerId);
                statement.executeUpdate();
            }
        }
    }

    @Test
    void postgresRegistryDeniesPendingGrantBeforeAdapterAndAllowsOnlyApprovedScopedGrant() throws Exception {
        sourceId = UUID.randomUUID();
        retailerId = UUID.randomUUID();
        insertSourceAndRetailer();
        insertPendingGrant();

        OfferSourceAdapter.SearchRequest request = new OfferSourceAdapter.SearchRequest(
                "latte", 45.4642, 9.19, 5, List.of(RETAILER_KEY), 20);
        assertFalse(authorizer.isAuthorizedForPriceSearch(SOURCE_KEY, request),
                "A PENDING database grant must never authorize a price search");

        AtomicInteger adapterCalls = new AtomicInteger();
        OfferSourceAdapter adapter = new OfferSourceAdapter() {
            @Override public String sourceId() { return SOURCE_KEY; }
            @Override public boolean isConfigured() { return true; }
            @Override public boolean isAuthorizedForDownstreamUse() { return true; }
            @Override public String authorizationRetailerKey() { return RETAILER_KEY; }
            @Override public SearchResult search(SearchRequest ignored) {
                adapterCalls.incrementAndGet();
                return new SearchResult(SOURCE_KEY, "Test ALDI", java.time.Instant.now(), true, List.of());
            }
        };

        OfferSearchOrchestrator denied = new OfferSearchOrchestrator(
                List.of(adapter), true, authorizer::isAuthorizedForPriceSearch);
        var deniedOutcome = denied.search(request);
        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, deniedOutcome.status());
        assertEquals(OfferSearchOrchestrator.SourceState.NOT_AUTHORIZED,
                deniedOutcome.sourceStatuses().get(0).state());
        assertEquals(0, adapterCalls.get(), "The real PostgreSQL denial must happen before any adapter call");

        approveGrant();
        assertTrue(authorizer.isAuthorizedForPriceSearch(SOURCE_KEY, request),
                "An evidence-complete, in-scope, current APPROVED grant should authorize FETCH and DISPLAY");

        OfferSearchOrchestrator allowed = new OfferSearchOrchestrator(
                List.of(adapter), true, authorizer::isAuthorizedForPriceSearch);
        var allowedOutcome = allowed.search(request);
        assertEquals(OfferSearchOrchestrator.SearchStatus.AVAILABLE, allowedOutcome.status());
        assertEquals(1, adapterCalls.get(), "The adapter may run only after the real DB grant is approved");
    }

    private void insertSourceAndRetailer() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO catalog_sources (id, name, owner_name, access_mode, source_key)
                    VALUES (?, 'Integration Test Source', 'CI', 'DIRECT_API', ?)
                    """)) {
                statement.setObject(1, sourceId);
                statement.setString(2, SOURCE_KEY);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO retailers (id, brand_key, name)
                    VALUES (?, ?, 'Integration Test Retailer')
                    """)) {
                statement.setObject(1, retailerId);
                statement.setString(2, RETAILER_KEY);
                statement.executeUpdate();
            }
        }
    }

    private void insertPendingGrant() throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO source_data_rights
                         (source_id, retailer_id, data_category, authorization_status)
                     VALUES (?, ?, 'PRICE', 'PENDING')
                     """)) {
            statement.setObject(1, sourceId);
            statement.setObject(2, retailerId);
            statement.executeUpdate();
        }
    }

    private void approveGrant() throws Exception {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE source_data_rights
                        SET authorization_status = 'APPROVED',
                            permitted_operations = ?,
                            territory_codes = ?,
                            permitted_purposes = ?,
                            provider_rights_confirmed = TRUE,
                            upstream_rights_confirmed = TRUE,
                            evidence_reference = 'test://signed-source-authorization',
                            terms_version = 'integration-test-v1',
                            valid_from = ?,
                            valid_until = ?,
                            reviewed_by = 'ci-integration-test',
                            reviewed_at = ?
                      WHERE source_id = ? AND retailer_id = ? AND data_category = 'PRICE'
                     """)) {
            statement.setArray(1, connection.createArrayOf("text", new String[]{"FETCH", "DISPLAY"}));
            statement.setArray(2, connection.createArrayOf("text", new String[]{"IT"}));
            statement.setArray(3, connection.createArrayOf("text", new String[]{"PRIVATE_TEST"}));
            statement.setObject(4, now.minusDays(1));
            statement.setObject(5, now.plusDays(1));
            statement.setObject(6, now);
            statement.setObject(7, sourceId);
            statement.setObject(8, retailerId);
            assertEquals(1, statement.executeUpdate());
        }
    }
}
