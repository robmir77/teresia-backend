package it.teresia.offers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /** Optional retailer scope owned by this adapter; used for least-privilege rights checks. */
    default String authorizationRetailerKey() { return null; }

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
            BigDecimal packageQuantity,
            String packageUnit,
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
            if ((packageQuantity == null) != (packageUnit == null)
                    || (packageQuantity != null && packageQuantity.signum() <= 0)) {
                throw new IllegalArgumentException("Package quantity and unit must be supplied together and quantity must be positive");
            }
            if (ean != null && !ean.isBlank() && !ean.matches("\\d{8}|\\d{12,14}")) {
                throw new IllegalArgumentException("EAN/GTIN must contain 8, 12, 13 or 14 digits");
            }
            if (validFrom != null && validUntil != null && !validUntil.isAfter(validFrom)) {
                throw new IllegalArgumentException("Offer validity end must be after its start");
            }
        }

        /**
         * Returns a comparable reference-unit price only when the package quantity
         * or an explicit quoted denominator is available. The package price remains
         * the authoritative shelf price and is never overwritten.
         */
        public Optional<UnitPriceNormalizer.ComparableUnitPrice> normalizedUnitPrice() {
            if (packageQuantity != null && packageUnit != null) {
                return UnitPriceNormalizer.fromPackage(amount, packageQuantity, packageUnit, currency);
            }
            if (unitAmount == null || unit == null || unit.isBlank()) return Optional.empty();

            String denominator = unit.trim().toLowerCase(java.util.Locale.ROOT);
            Matcher matcher = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)\\s*(kg|g|mg|l|cl|ml|pz|pezzi?|m|cm|m2|m²|cm2|cm²)$")
                    .matcher(denominator);
            if (matcher.matches()) {
                return UnitPriceNormalizer.fromQuotedUnitPrice(
                        unitAmount, new BigDecimal(matcher.group(1)), matcher.group(2), currency);
            }
            if (denominator.startsWith("€/")) {
                return UnitPriceNormalizer.fromQuotedUnitPrice(
                        unitAmount, BigDecimal.ONE, denominator.substring(2), currency);
            }
            return Optional.empty();
        }
    }
}
