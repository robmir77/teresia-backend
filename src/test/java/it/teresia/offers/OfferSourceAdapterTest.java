package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class OfferSourceAdapterTest {

    @Test
    void searchRequestDefensivelyCopiesRetailerFilters() {
        List<String> filters = new ArrayList<>(List.of("retailer-a"));
        var request = new OfferSourceAdapter.SearchRequest(
                "latte", 45.4642, 9.19, 5, filters, 20);

        filters.add("retailer-b");

        assertEquals(List.of("retailer-a"), request.retailerKeys());
        assertThrows(UnsupportedOperationException.class,
                () -> request.retailerKeys().add("retailer-c"));
    }

    @Test
    void searchResultDefensivelyCopiesOffers() {
        List<OfferSourceAdapter.Offer> offers = new ArrayList<>();
        var result = new OfferSourceAdapter.SearchResult(
                "licensed-source", "Licensed source", Instant.parse("2026-12-28T07:30:00Z"),
                true, offers);

        offers.add(null);

        assertEquals(List.of(), result.offers());
        assertThrows(UnsupportedOperationException.class,
                () -> result.offers().add(null));
    }
    @Test
    void acceptsValidNormalizedOffer() {
        assertDoesNotThrow(() -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", "Brand", "8001234567890",
                new BigDecimal("1.49"), "EUR", new BigDecimal("0.149"), "100ml", null, null,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z"),
                true, "Con carta fedeltà", "https://example.invalid/offer"));
    }

    @Test
    void rejectsNegativePriceInvalidCurrencyAndMalformedEan() {
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, "8001234567890",
                new BigDecimal("-0.01"), "EUR", null, null, null, null, null, null,
                false, null, null));
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, "8001234567890",
                new BigDecimal("1.49"), "EURO", null, null, null, null, null, null,
                false, null, null));
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, "12345",
                new BigDecimal("1.49"), "EUR", null, null, null, null, null, null,
                false, null, null));
    }

    @Test
    void rejectsInvertedValidityWindow() {
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, null,
                new BigDecimal("1.49"), "EUR", null, null, null, null,
                Instant.parse("2026-12-31T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"),
                false, null, null));
    }


    @Test
    void calculatesComparableUnitPriceFromPackageQuantityOrExplicitQuote() {
        var packageOffer = new OfferSourceAdapter.Offer(
                "offer-package", "retailer-a", "store-1", "Pasta", null, null,
                new BigDecimal("2.00"), "EUR", null, null, new BigDecimal("500"), "g",
                null, null, false, null, null);
        var quotedOffer = new OfferSourceAdapter.Offer(
                "offer-quoted", "retailer-a", "store-1", "Latte", null, null,
                new BigDecimal("1.49"), "EUR", new BigDecimal("0.149"), "100ml",
                null, null, null, null, false, null, null);

        assertEquals(0, new BigDecimal("4.00").compareTo(
                packageOffer.normalizedUnitPrice().orElseThrow().amountPerReferenceUnit()));
        assertEquals("kg", packageOffer.normalizedUnitPrice().orElseThrow().referenceUnit());
        assertEquals(0, new BigDecimal("1.49").compareTo(
                quotedOffer.normalizedUnitPrice().orElseThrow().amountPerReferenceUnit()));
        assertEquals("l", quotedOffer.normalizedUnitPrice().orElseThrow().referenceUnit());
    }

    @Test
    void rejectsIncompleteOrNonPositivePackageQuantity() {
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, null,
                new BigDecimal("1.49"), "EUR", null, null, new BigDecimal("500"), null,
                null, null, false, null, null));
        assertThrows(IllegalArgumentException.class, () -> new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Latte", null, null,
                new BigDecimal("1.49"), "EUR", null, null, BigDecimal.ZERO, "g",
                null, null, false, null, null));
    }

}
