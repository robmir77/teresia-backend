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
    }
}
