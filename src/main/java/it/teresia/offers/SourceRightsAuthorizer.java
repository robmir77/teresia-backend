package it.teresia.offers;

import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads approved, current rights from PostgreSQL before a commercial adapter is invoked.
 * A retailer-scoped grant is required for every retailer in a filtered search. An unfiltered
 * search requires an explicit source-wide grant; partial coverage is not treated as consent.
 */
@ApplicationScoped
public class SourceRightsAuthorizer implements SourceRightsChecker {
    private static final String RIGHTS_SQL = """
            SELECT r.data_category, r.retailer_id::text, rt.brand_key,
                   r.permitted_operations, r.territory_codes, r.permitted_purposes,
                   r.provider_rights_confirmed, r.upstream_rights_confirmed,
                   r.evidence_reference, r.terms_version, r.valid_from, r.valid_until,
                   r.reviewed_by, r.reviewed_at
              FROM source_data_rights r
              JOIN catalog_sources cs ON cs.id = r.source_id
              LEFT JOIN retailers rt ON rt.id = r.retailer_id
             WHERE cs.source_key = ?
               AND r.data_category = 'PRICE'
               AND r.authorization_status = 'APPROVED'
            """;

    @Inject AgroalDataSource dataSource;

    @ConfigProperty(name = "teresia.sources.authorization.territory", defaultValue = "IT")
    String territory;

    @ConfigProperty(name = "teresia.sources.authorization.purpose", defaultValue = "PRIVATE_TEST")
    String purpose;

    @Override
    public boolean isAuthorizedForPriceSearch(String sourceKey, OfferSourceAdapter.SearchRequest request) {
        if (sourceKey == null || sourceKey.isBlank() || request == null) return false;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(RIGHTS_SQL)) {
            statement.setString(1, sourceKey);
            try (ResultSet rows = statement.executeQuery()) {
                List<ScopedGrant> grants = new ArrayList<>();
                while (rows.next()) grants.add(readGrant(rows));
                if (grants.isEmpty()) return false;

                if (request.retailerKeys().isEmpty()) {
                    return grants.stream()
                            .filter(grant -> grant.retailerId() == null)
                            .anyMatch(grant -> allows(grant, null));
                }

                for (String retailerKey : request.retailerKeys()) {
                    boolean allowed = grants.stream()
                            .filter(grant -> grant.retailerId() == null
                                    || retailerKey.equals(grant.retailerKey()))
                            .anyMatch(grant -> allows(grant, grant.retailerId()));
                    if (!allowed) return false;
                }
                return true;
            }
        } catch (SQLException | RuntimeException exception) {
            // Database errors and malformed registry rows are authorization failures.
            return false;
        }
    }

    private boolean allows(ScopedGrant scoped, String retailerId) {
        Instant now = Instant.now();
        var grant = scoped.grant();
        var fetch = new SourceRightsPolicy.Request(SourceRightsPolicy.DataCategory.PRICE,
                retailerId, territory, "FETCH", purpose);
        var display = new SourceRightsPolicy.Request(SourceRightsPolicy.DataCategory.PRICE,
                retailerId, territory, "DISPLAY", purpose);
        return SourceRightsPolicy.evaluate(grant, fetch, now).allowed()
                && SourceRightsPolicy.evaluate(grant, display, now).allowed();
    }

    private static ScopedGrant readGrant(ResultSet rows) throws SQLException {
        String retailerId = rows.getString("retailer_id");
        String retailerKey = rows.getString("brand_key");
        var grant = new SourceRightsPolicy.Grant(
                SourceRightsPolicy.Status.valueOf("APPROVED"),
                SourceRightsPolicy.DataCategory.valueOf(rows.getString("data_category")),
                retailerId,
                strings(rows.getArray("permitted_operations")),
                strings(rows.getArray("territory_codes")),
                strings(rows.getArray("permitted_purposes")),
                rows.getBoolean("provider_rights_confirmed"),
                rows.getBoolean("upstream_rights_confirmed"),
                rows.getString("evidence_reference"),
                rows.getString("terms_version"),
                instant(rows, "valid_from"),
                instant(rows, "valid_until"),
                rows.getString("reviewed_by"),
                instant(rows, "reviewed_at"));
        return new ScopedGrant(grant, retailerId, retailerKey);
    }

    private static Set<String> strings(Array array) throws SQLException {
        if (array == null) return Set.of();
        Object value = array.getArray();
        if (!(value instanceof Object[] values)) return Set.of();
        java.util.HashSet<String> result = new java.util.HashSet<>();
        for (Object item : values) if (item != null) result.add(item.toString());
        return Set.copyOf(result);
    }

    private static Instant instant(ResultSet rows, String column) throws SQLException {
        OffsetDateTime value = rows.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private record ScopedGrant(SourceRightsPolicy.Grant grant, String retailerId, String retailerKey) {}
}
