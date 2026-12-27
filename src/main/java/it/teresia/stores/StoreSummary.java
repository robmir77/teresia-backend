package it.teresia.stores;

import java.time.Instant;
import java.util.UUID;

public record StoreSummary(
        UUID id,
        UUID retailerId,
        String retailerName,
        String operatorName,
        String name,
        String address,
        String municipality,
        String postalCode,
        String province,
        String region,
        String countryCode,
        double latitude,
        double longitude,
        Instant locationVerifiedAt,
        Double coordinateAccuracyMeters,
        Double distanceMeters,
        String distanceType,
        String imageUrl) {
}
