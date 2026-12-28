package it.teresia.api;

import it.teresia.offers.OfferSourceAdapter;
import it.teresia.stores.StoreCatalogRepository;
import it.teresia.stores.StoreSummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfferMapSearchServiceTest {

    private static final Instant CHECKED_AT = Instant.parse("2026-12-28T08:30:00Z");
    private static final Instant VALID_FROM = Instant.parse("2026-12-27T00:00:00Z");
    private static final Instant VALID_UNTIL = Instant.parse("2026-12-31T23:59:59Z");
    private static final UUID STORE_NEAR = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID STORE_FAR = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID STORE_MISMATCH = UUID.fromString("10000000-0000-0000-0000-000000000003");

    @Test
    void assemblesVerifiedStorePriceValiditySourceAndUnitPriceSortedContract() {
        StoreCatalogRepository stores = storeRepository();
        OfferSourceAdapter adapter = adapter(List.of(
                offer("offer-near", "retailer-a", STORE_NEAR, "2.00", "500", "g"),
                offer("offer-far", "retailer-a", STORE_FAR, "3.00", "1000", "g"),
                offer("offer-wrong-retailer", "retailer-b", STORE_MISMATCH, "1.00", "100", "g")));

        OfferMapSearchService service = new OfferMapSearchService(List.of(adapter), true, stores);
        var result = service.search(request(), "unitPrice");

        assertFalse(result.unavailable());
        assertEquals("partial", result.response().completeness());
        assertEquals(1, result.response().sources().size());
        assertEquals("success", result.response().sources().get(0).status());
        assertEquals(2, result.response().results().size());

        var cheapestUnit = result.response().results().get(0);
        assertEquals(STORE_FAR, cheapestUnit.store().id());
        assertEquals(0, new BigDecimal("3.00").compareTo(cheapestUnit.price().amount()));
        assertEquals(0, new BigDecimal("3.00").compareTo(cheapestUnit.price().unitAmount()));
        assertEquals("€/kg", cheapestUnit.price().unit());
        assertEquals("Latte", cheapestUnit.product().name());
        assertEquals(VALID_FROM.atZone(java.time.ZoneOffset.UTC).toLocalDate(), cheapestUnit.validity().from());
        assertEquals(VALID_UNTIL.atZone(java.time.ZoneOffset.UTC).toLocalDate(), cheapestUnit.validity().to());
        assertEquals(List.of("Promozione valida fino a esaurimento scorte"), cheapestUnit.validity().conditions());
        assertEquals("licensed-source", cheapestUnit.source().id());
        assertEquals(CHECKED_AT, cheapestUnit.checkedAt());
        assertEquals("conditional", cheapestUnit.comparisonStatus());
    }

    @Test
    void sortsByVerifiedPostgisDistanceAndNeverUsesAnUnverifiedAssociation() {
        OfferSourceAdapter adapter = adapter(List.of(
                offer("offer-near", "retailer-a", STORE_NEAR, "2.00", "500", "g"),
                offer("offer-far", "retailer-a", STORE_FAR, "3.00", "1000", "g"),
                offer("offer-wrong-retailer", "retailer-b", STORE_MISMATCH, "1.00", "100", "g")));
        OfferMapSearchService service = new OfferMapSearchService(List.of(adapter), true, storeRepository());

        var result = service.search(request(), "distance");

        assertEquals(STORE_FAR, result.response().results().get(0).store().id());
        assertEquals(500L, result.response().results().get(0).distanceMeters());
        assertEquals("straight_line", result.response().results().get(0).distanceType());
        assertEquals(STORE_NEAR, result.response().results().get(1).store().id());
        assertTrue(result.response().results().stream()
                .noneMatch(item -> item.store().id().equals(STORE_MISMATCH)));
    }

    private static OfferSourceAdapter.SearchRequest request() {
        return new OfferSourceAdapter.SearchRequest("latte", 45.4642, 9.19, 5, List.of(), 20);
    }

    private static OfferSourceAdapter.Offer offer(String id, String retailer, UUID store,
                                                   String amount, String quantity, String unit) {
        return new OfferSourceAdapter.Offer(
                id, retailer, store.toString(), "Latte", "Brand", "8001234567890",
                new BigDecimal(amount), "EUR", null, null, new BigDecimal(quantity), unit,
                VALID_FROM, VALID_UNTIL, false,
                "Promozione valida fino a esaurimento scorte", "https://example.test/offer/" + id);
    }

    private static OfferSourceAdapter adapter(List<OfferSourceAdapter.Offer> offers) {
        return new OfferSourceAdapter() {
            @Override public String sourceId() { return "licensed-source"; }
            @Override public boolean isConfigured() { return true; }
            @Override public boolean isAuthorizedForDownstreamUse() { return true; }
            @Override public SearchResult search(SearchRequest request) {
                return new SearchResult("licensed-source", "Licensed source", CHECKED_AT, true, offers);
            }
        };
    }

    private static StoreCatalogRepository storeRepository() {
        StoreSummary near = store(STORE_NEAR, 1200L);
        StoreSummary far = store(STORE_FAR, 500L);
        Map<UUID, StoreSummary> known = Map.of(STORE_NEAR, near, STORE_FAR, far);
        return new StoreCatalogRepository() {
            @Override
            public Optional<StoreSummary> findVerifiedOfferStore(UUID storeId, String retailerKey,
                    double latitude, double longitude, double radiusKm) {
                if (!"retailer-a".equals(retailerKey)) return Optional.empty();
                return Optional.ofNullable(known.get(storeId));
            }
        };
    }

    private static StoreSummary store(UUID id, long distance) {
        return new StoreSummary(id, UUID.fromString("20000000-0000-0000-0000-000000000001"),
                "Retailer A", "Operator A", "Store " + id, "Via Roma 1", "Milano",
                "20100", "MI", "Lombardia", "IT", 45.4642, 9.19, CHECKED_AT,
                10.0, distance, "straight_line", null);
    }
}
