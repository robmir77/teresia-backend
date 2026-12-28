package it.teresia.api;

import it.teresia.offers.OfferSourceAdapter;
import it.teresia.offers.UnitPriceNormalizer;

import java.math.BigDecimal;
import java.util.Optional;

/** Transient REST projection; package price and normalized reference price remain distinct. */
public record OfferPriceView(
        BigDecimal amount,
        String currency,
        BigDecimal regularAmount,
        BigDecimal unitAmount,
        String unit,
        boolean loyaltyRequired) {

    public static OfferPriceView from(OfferSourceAdapter.Offer offer) {
        if (offer == null) throw new IllegalArgumentException("Offer is required");
        Optional<UnitPriceNormalizer.ComparableUnitPrice> normalized = offer.normalizedUnitPrice();
        return new OfferPriceView(
                offer.amount(),
                offer.currency(),
                null,
                normalized.map(UnitPriceNormalizer.ComparableUnitPrice::amountPerReferenceUnit).orElse(null),
                normalized.map(UnitPriceNormalizer.ComparableUnitPrice::displayUnit).orElse(null),
                offer.loyaltyRequired());
    }
}
