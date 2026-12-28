package it.teresia.stores;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class StoreCatalogRepository {
    @Inject
    DataSource dataSource;

    public List<StoreSummary> findNearby(double latitude, double longitude, double radiusKm,
                                         int limit, List<String> retailerKeys) {
        StringBuilder sql = new StringBuilder("""
                SELECT s.id, s.retailer_id, r.name AS retailer_name, COALESCE(ro.legal_name, s.operator_name) AS operator_name, s.name,
                       s.address_line, s.municipality, s.postal_code, s.province, s.region,
                       s.country_code, s.latitude, s.longitude, s.location_verified_at,
                       s.coordinate_accuracy_meters, COALESCE(s.image_url, r.logo_url) AS image_url,
                       ST_Distance(s.location,
                           ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_meters
                FROM stores s
                JOIN retailers r ON r.id = s.retailer_id
                LEFT JOIN retail_operators ro ON ro.id = s.operator_id AND ro.status = 'ACTIVE'
                JOIN catalog_sources cs ON cs.id = s.source_id
                WHERE s.status = 'ACTIVE'
                  AND r.status = 'ACTIVE'
                  AND cs.enabled = TRUE
                  AND cs.rights_status = 'APPROVED'
                  AND ST_DWithin(s.location,
                      ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
                """);
        if (retailerKeys != null && !retailerKeys.isEmpty()) {
            sql.append(" AND r.brand_key IN (")
                    .append(String.join(",", java.util.Collections.nCopies(retailerKeys.size(), "?")))
                    .append(")");
        }
        sql.append(" ORDER BY distance_meters ASC LIMIT ?");

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int index = 1;
            statement.setDouble(index++, longitude);
            statement.setDouble(index++, latitude);
            statement.setDouble(index++, longitude);
            statement.setDouble(index++, latitude);
            statement.setDouble(index++, radiusKm * 1000.0);
            if (retailerKeys != null) {
                for (String retailerKey : retailerKeys) {
                    statement.setString(index++, retailerKey);
                }
            }
            statement.setInt(index, limit);
            try (ResultSet rs = statement.executeQuery()) {
                List<StoreSummary> stores = new ArrayList<>();
                while (rs.next()) {
                    stores.add(mapSummary(rs, rs.getDouble("distance_meters")));
                }
                return stores;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to query the store catalog", e);
        }
    }

    /**
     * Resolves an offer to one active, rights-approved store only when the source
     * retailer key matches and the store coordinates have been verified.
     * Distance is calculated by PostGIS from the search origin, in metres.
     */
    public Optional<StoreSummary> findVerifiedOfferStore(
            UUID storeId, String retailerKey, double latitude, double longitude, double radiusKm) {
        if (storeId == null || retailerKey == null || retailerKey.isBlank()
                || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || !Double.isFinite(radiusKm) || radiusKm < 0.5 || radiusKm > 50) {
            return Optional.empty();
        }
        String sql = """
                SELECT s.id, s.retailer_id, r.name AS retailer_name,
                       COALESCE(ro.legal_name, s.operator_name) AS operator_name, s.name,
                       s.address_line, s.municipality, s.postal_code, s.province, s.region,
                       s.country_code, s.latitude, s.longitude, s.location_verified_at,
                       s.coordinate_accuracy_meters, COALESCE(s.image_url, r.logo_url) AS image_url,
                       ST_Distance(s.location,
                           ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_meters
                FROM stores s
                JOIN retailers r ON r.id = s.retailer_id
                LEFT JOIN retail_operators ro ON ro.id = s.operator_id AND ro.status = 'ACTIVE'
                JOIN catalog_sources cs ON cs.id = s.source_id
                WHERE s.id = ?
                  AND r.brand_key = ?
                  AND s.status = 'ACTIVE'
                  AND r.status = 'ACTIVE'
                  AND s.location_verified_at IS NOT NULL
                  AND cs.enabled = TRUE
                  AND cs.rights_status = 'APPROVED'
                  AND ST_DWithin(s.location,
                      ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setDouble(1, longitude);
            statement.setDouble(2, latitude);
            statement.setObject(3, storeId);
            statement.setString(4, retailerKey);
            statement.setDouble(5, longitude);
            statement.setDouble(6, latitude);
            statement.setDouble(7, radiusKm * 1000.0);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(mapSummary(rs, rs.getDouble("distance_meters")));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to verify offer store association", e);
        }
    }

    public Optional<StoreDetail> findById(UUID storeId) {
        String sql = """
                SELECT s.id, s.retailer_id, r.name AS retailer_name,
                       COALESCE(ro.legal_name, s.operator_name) AS operator_name, s.name,
                       s.address_line, s.municipality, s.postal_code, s.province, s.region,
                       s.country_code, s.latitude, s.longitude, s.location_verified_at,
                       s.coordinate_accuracy_meters, COALESCE(s.image_url, r.logo_url) AS image_url,
                       s.phone, s.website
                FROM stores s
                JOIN retailers r ON r.id = s.retailer_id
                LEFT JOIN retail_operators ro ON ro.id = s.operator_id AND ro.status = 'ACTIVE'
                JOIN catalog_sources cs ON cs.id = s.source_id
                WHERE s.id = ? AND s.status = 'ACTIVE' AND r.status = 'ACTIVE'
                  AND cs.enabled = TRUE AND cs.rights_status = 'APPROVED'
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, storeId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new StoreDetail(mapSummary(rs, null),
                        rs.getString("phone"), rs.getString("website")));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to read the store catalog", e);
        }
    }

    private StoreSummary mapSummary(ResultSet rs, Double distanceMeters) throws SQLException {
        Timestamp verifiedAt = rs.getTimestamp("location_verified_at");
        double accuracy = rs.getDouble("coordinate_accuracy_meters");
        Double nullableAccuracy = rs.wasNull() ? null : accuracy;
        String imageUrl = rs.getString("image_url");
        return new StoreSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("retailer_id", UUID.class),
                rs.getString("retailer_name"),
                rs.getString("operator_name"),
                rs.getString("name"),
                rs.getString("address_line"),
                rs.getString("municipality"),
                rs.getString("postal_code"),
                rs.getString("province"),
                rs.getString("region"),
                rs.getString("country_code"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                verifiedAt == null ? null : verifiedAt.toInstant(),
                nullableAccuracy,
                distanceMeters == null ? null : Math.round(distanceMeters),
                distanceMeters == null ? null : "straight_line",
                imageUrl);
    }
}
