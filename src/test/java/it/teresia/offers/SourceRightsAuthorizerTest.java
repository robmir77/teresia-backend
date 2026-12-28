package it.teresia.offers;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class SourceRightsAuthorizerTest {
    @Inject AgroalDataSource dataSource;
    @Inject SourceRightsAuthorizer authorizer;

    @Test
    void requiresAnApprovedGrantForEveryRequestedRetailerAndRejectsUnfilteredSearch() throws SQLException {
        UUID sourceId = UUID.randomUUID();
        UUID retailerId = UUID.randomUUID();
        String sourceKey = "rights-test-" + sourceId.toString().substring(0, 8);
        try {
            insertSource(sourceId, sourceKey);
            insertRetailer(retailerId);
            insertApprovedPriceGrant(sourceId, retailerId);

            var selectedRetailer = new OfferSourceAdapter.SearchRequest(
                    "latte", 45.4642, 9.19, 5, List.of("rights-test-retailer"), 20);
            var unfiltered = new OfferSourceAdapter.SearchRequest(
                    "latte", 45.4642, 9.19, 5, List.of(), 20);
            var unknownRetailer = new OfferSourceAdapter.SearchRequest(
                    "latte", 45.4642, 9.19, 5, List.of("unknown-retailer"), 20);

            assertTrue(authorizer.isAuthorizedForPriceSearch(sourceKey, selectedRetailer));
            assertFalse(authorizer.isAuthorizedForPriceSearch(sourceKey, unfiltered));
            assertFalse(authorizer.isAuthorizedForPriceSearch(sourceKey, unknownRetailer));
            assertFalse(authorizer.isAuthorizedForPriceSearch("missing-source", selectedRetailer));
        } finally {
            cleanup(sourceId, retailerId);
        }
    }


    @Test
    void databaseRejectsApprovalWithoutUpstreamRightsAndEvidence() throws SQLException {
        UUID sourceId = UUID.randomUUID();
        UUID retailerId = UUID.randomUUID();
        String sourceKey = "rights-invalid-" + sourceId.toString().substring(0, 8);
        try {
            insertSource(sourceId, sourceKey);
            insertRetailer(retailerId);
            assertThrows(SQLException.class, () -> {
                try (Connection c = dataSource.getConnection();
                     PreparedStatement s = c.prepareStatement("""
                             INSERT INTO source_data_rights(
                               source_id, retailer_id, data_category, authorization_status,
                               permitted_operations, territory_codes, permitted_purposes,
                               provider_rights_confirmed, upstream_rights_confirmed,
                               evidence_reference, terms_version, reviewed_by, reviewed_at
                             ) VALUES (?, ?, 'PRICE', 'APPROVED',
                               ARRAY['FETCH','DISPLAY'], ARRAY['IT'], ARRAY['PRIVATE_TEST'],
                               TRUE, FALSE, NULL, NULL, NULL, NULL)
                             """)) {
                    s.setObject(1, sourceId); s.setObject(2, retailerId); s.executeUpdate();
                }
            });
        } finally {
            cleanup(sourceId, retailerId);
        }
    }

    private void insertSource(UUID id, String key) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "INSERT INTO catalog_sources(id, name, owner_name, access_mode, rights_status, enabled, source_key) "
                             + "VALUES (?, ?, ?, 'PARTNER_FEED', 'APPROVED', TRUE, ?)")) {
            s.setObject(1, id); s.setString(2, "Rights test"); s.setString(3, "Teresia test");
            s.setString(4, key); s.executeUpdate();
        }
    }

    private void insertRetailer(UUID id) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "INSERT INTO retailers(id, brand_key, name) VALUES (?, 'rights-test-retailer', 'Rights Test Retailer')")) {
            s.setObject(1, id); s.executeUpdate();
        }
    }

    private void insertApprovedPriceGrant(UUID sourceId, UUID retailerId) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement("""
                     INSERT INTO source_data_rights(
                       source_id, retailer_id, data_category, authorization_status,
                       permitted_operations, territory_codes, permitted_purposes,
                       provider_rights_confirmed, upstream_rights_confirmed,
                       evidence_reference, terms_version, valid_from, valid_until,
                       reviewed_by, reviewed_at
                     ) VALUES (?, ?, 'PRICE', 'APPROVED',
                       ARRAY['FETCH','DISPLAY'], ARRAY['IT'], ARRAY['PRIVATE_TEST'],
                       TRUE, TRUE, 'agreement://test/rights', 'v1',
                       NOW() - INTERVAL '1 day', NOW() + INTERVAL '30 days',
                       'test-reviewer', NOW())
                     """)) {
            s.setObject(1, sourceId); s.setObject(2, retailerId); s.executeUpdate();
        }
    }

    private void cleanup(UUID sourceId, UUID retailerId) throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            try (PreparedStatement s = c.prepareStatement("DELETE FROM source_data_rights WHERE source_id = ?")) {
                s.setObject(1, sourceId); s.executeUpdate();
            }
            try (PreparedStatement s = c.prepareStatement("DELETE FROM catalog_sources WHERE id = ?")) {
                s.setObject(1, sourceId); s.executeUpdate();
            }
            try (PreparedStatement s = c.prepareStatement("DELETE FROM retailers WHERE id = ?")) {
                s.setObject(1, retailerId); s.executeUpdate();
            }
        }
    }
}
