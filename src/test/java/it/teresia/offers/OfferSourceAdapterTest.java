package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
