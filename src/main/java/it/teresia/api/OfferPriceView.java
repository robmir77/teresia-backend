package it.teresia.api;

import it.teresia.offers.OfferSourceAdapter;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Transient REST projection for package and reference-unit prices.
 * The quoted source denominator is never exposed as the consumer-facing unit:
 * unitAmount/unit always contain the normalized reference-unit price, when known.
 */
public record OfferPriceView(
        BigDecimal amount,
        String currency,
        BigDecimal unitAmount,
        String unit) {

    public static OfferPriceView from(OfferSourceAdapter.Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer is required");
        }
        Optional<it.teresia.offers.UnitPriceNormalizer.ComparableUnitPrice> normalized =
                offer.normalizedUnitPrice();
        return new OfferPriceView(
                offer.amount(),
                offer.currency(),
                normalized.map(it.teresia.offers.UnitPriceNormalizer.ComparableUnitPrice::amountPerReferenceUnit)
                        .orElse(null),
                normalized.map(it.teresia.offers.UnitPriceNormalizer.ComparableUnitPrice::displayUnit)
                        .orElse(null));
    }
}
