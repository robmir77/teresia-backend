package it.teresia.offers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Provider-neutral boundary for licensed retail offer feeds.
 *
 * Implementations must not be registered or invoked until the source has
 * passed the commercial/legal G1 gate and downstream display rights are recorded.
 */
public interface OfferSourceAdapter {

    String sourceId();

    boolean isConfigured();

    boolean isAuthorizedForDownstreamUse();

    SearchResult search(SearchRequest request);

    record SearchRequest(
            String query,
            double latitude,
            double longitude,
            double radiusKm,
            List<String> retailerKeys,
            int limit) {
        public SearchRequest {
            retailerKeys = retailerKeys == null ? List.of() : List.copyOf(retailerKeys);
        }
    }

    record SearchResult(
            String sourceId,
            String sourceName,
            Instant checkedAt,
            boolean complete,
            List<Offer> offers) {
        public SearchResult {
            offers = offers == null ? List.of() : List.copyOf(offers);
        }
    }

    /**
     * Normalized offer payload. Source identifiers and validity/loyalty
     * conditions are retained so the consumer can explain the offer accurately.
     */
    record Offer(
            String sourceOfferId,
            String retailerKey,
            String storeId,
            String productName,
            String brand,
            String ean,
            BigDecimal amount,
            String currency,
            BigDecimal unitAmount,
            String unit,
            Instant validFrom,
            Instant validUntil,
            boolean loyaltyRequired,
            String conditions,
            String sourceUrl) {
        public Offer {
            if (sourceOfferId == null || sourceOfferId.isBlank()
                    || retailerKey == null || retailerKey.isBlank()
                    || productName == null || productName.isBlank()) {
                throw new IllegalArgumentException("Offer identity and product name are required");
            }
            if (amount == null || amount.signum() < 0
                    || currency == null || !currency.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("Offer price and ISO currency are required");
            }
            if (unitAmount != null && unitAmount.signum() < 0) {
                throw new IllegalArgumentException("Unit price cannot be negative");
            }
            if (ean != null && !ean.isBlank() && !ean.matches("\\d{8}|\\d{12,14}")) {
                throw new IllegalArgumentException("EAN/GTIN must contain 8, 12, 13 or 14 digits");
            }
            if (validFrom != null && validUntil != null && !validUntil.isAfter(validFrom)) {
                throw new IllegalArgumentException("Offer validity end must be after its start");
            }
        }
    }
}
