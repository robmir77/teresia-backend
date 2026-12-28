package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class OfferSearchOrchestratorTest {

    @Test
    void disabledGateNeverInspectsOrInvokesConfiguredAuthorizedAdapter() {
        AtomicInteger calls = new AtomicInteger();
        OfferSourceAdapter adapter = adapter("source-a", true, true, request -> {
            calls.incrementAndGet();
            return result("source-a", true);
        });

        var outcome = new OfferSearchOrchestrator(List.of(adapter), false, (source, request) -> true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(0, calls.get());
        assertNull(outcome.checkedAt());
        assertEquals(List.of(), outcome.sourceStatuses());
    }

    @Test
    void recordsUnconfiguredAndUnauthorizedSourcesWithoutInvokingThem() {
        AtomicInteger calls = new AtomicInteger();
        var unconfigured = adapter("source-a", false, true, request -> {
            calls.incrementAndGet();
            return result("source-a", true);
        });
        var unauthorized = adapter("source-b", true, false, request -> {
            calls.incrementAndGet();
            return result("source-b", true);
        });

        var outcome = new OfferSearchOrchestrator(List.of(unconfigured, unauthorized), true, (source, request) -> true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(0, calls.get());
        assertEquals(2, outcome.sourceStatuses().size());
        assertEquals(OfferSearchOrchestrator.SourceState.UNAVAILABLE, outcome.sourceStatuses().get(0).state());
        assertEquals(OfferSearchOrchestrator.SourceState.NOT_AUTHORIZED, outcome.sourceStatuses().get(1).state());
    }

    @Test
    void reportsPartialAndPerSourceDiagnosticsWhenAnAuthorizedSourceFails() {
        OfferSourceAdapter successful = adapter("source-a", true, true, request -> result("source-a", true));
        OfferSourceAdapter failing = adapter("source-b", true, true, request -> {
            throw new IllegalStateException("private provider error must not leak");
        });

        var outcome = new OfferSearchOrchestrator(List.of(successful, failing), true, (source, request) -> true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.PARTIAL, outcome.status());
        assertEquals(List.of("source-a"), outcome.successfulSourceIds());
        assertEquals(Instant.parse("2026-12-28T07:30:00Z"), outcome.checkedAt());
        assertEquals(2, outcome.sourceStatuses().size());
        assertEquals(OfferSearchOrchestrator.SourceState.SUCCESS, outcome.sourceStatuses().get(0).state());
        assertEquals(OfferSearchOrchestrator.SourceState.UNAVAILABLE, outcome.sourceStatuses().get(1).state());
        assertEquals("Fonte temporaneamente non disponibile", outcome.sourceStatuses().get(1).coverageNote());
        assertNotNull(outcome.sourceStatuses().get(0).latencyMs());
    }

    @Test
    void rejectsResponseWithMismatchedSourceIdentity() {
        OfferSourceAdapter adapter = adapter("source-a", true, true,
                request -> result("unexpected-source", true));

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true, (source, request) -> true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(OfferSearchOrchestrator.SourceState.UNAVAILABLE, outcome.sourceStatuses().get(0).state());
    }

    @Test
    void marksIncompleteSourceResponseAsPartial() {
        OfferSourceAdapter adapter = adapter("source-a", true, true,
                request -> result("source-a", false));

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true, (source, request) -> true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.PARTIAL, outcome.status());
        assertEquals(OfferSearchOrchestrator.SourceState.PARTIAL, outcome.sourceStatuses().get(0).state());
    }


    @Test
    void rightsRegistryDenialPreventsAdapterInvocation() {
        AtomicInteger calls = new AtomicInteger();
        OfferSourceAdapter adapter = adapter("source-a", true, true, request -> {
            calls.incrementAndGet();
            return result("source-a", true);
        });

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true,
                (source, request) -> false).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(0, calls.get());
        assertEquals(OfferSearchOrchestrator.SourceState.NOT_AUTHORIZED, outcome.sourceStatuses().get(0).state());
    }

    @Test
    void passesAdapterOwnedRetailerScopeToRightsCheckerForUnfilteredSearch() {
        AtomicInteger authorizedForEsselunga = new AtomicInteger();
        OfferSourceAdapter adapter = new OfferSourceAdapter() {
            @Override public String sourceId() { return "esselunga"; }
            @Override public boolean isConfigured() { return true; }
            @Override public boolean isAuthorizedForDownstreamUse() { return true; }
            @Override public String authorizationRetailerKey() { return "esselunga"; }
            @Override public SearchResult search(SearchRequest request) { return result("esselunga", true); }
        };

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true, (source, scopedRequest) -> {
            if (scopedRequest.retailerKeys().equals(List.of("esselunga"))) authorizedForEsselunga.incrementAndGet();
            return true;
        }).search(request());

        assertEquals(1, authorizedForEsselunga.get());
        assertEquals(OfferSearchOrchestrator.SearchStatus.AVAILABLE, outcome.status());
    }


    @Test
    void aldiSourceRequiresAldiScopedGrantBeforeAnyEndpointInvocation() {
        AtomicInteger calls = new AtomicInteger();
        OfferSourceAdapter aldi = new OfferSourceAdapter() {
            @Override public String sourceId() { return "aldi"; }
            @Override public boolean isConfigured() { return true; }
            @Override public boolean isAuthorizedForDownstreamUse() { return true; }
            @Override public String authorizationRetailerKey() { return "aldi"; }
            @Override public SearchResult search(SearchRequest request) {
                calls.incrementAndGet();
                return result("aldi", false);
            }
        };

        var outcome = new OfferSearchOrchestrator(List.of(aldi), true, (source, scopedRequest) -> {
            assertEquals("aldi", source);
            assertEquals(List.of("aldi"), scopedRequest.retailerKeys());
            return false; // Neon has no APPROVED PRICE grant for ALDI.
        }).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(OfferSearchOrchestrator.SourceState.NOT_AUTHORIZED, outcome.sourceStatuses().get(0).state());
        assertEquals(0, calls.get(), "ALDI HTTP adapter must not be invoked without its retailer-scoped grant");
    }

    private static OfferSourceAdapter.SearchRequest request() {
        return new OfferSourceAdapter.SearchRequest("latte", 45.4642, 9.19, 5, List.of(), 20);
    }

    private static OfferSourceAdapter.SearchResult result(String sourceId, boolean complete) {
        return new OfferSourceAdapter.SearchResult(sourceId, sourceId,
                Instant.parse("2026-12-28T07:30:00Z"), complete, List.of());
    }

    private static OfferSourceAdapter adapter(
            String id, boolean configured, boolean authorized,
            SearchFunction searchFunction) {
        return new OfferSourceAdapter() {
            @Override public String sourceId() { return id; }
            @Override public boolean isConfigured() { return configured; }
            @Override public boolean isAuthorizedForDownstreamUse() { return authorized; }
            @Override public SearchResult search(SearchRequest request) { return searchFunction.search(request); }
        };
    }

    @FunctionalInterface
    private interface SearchFunction {
        OfferSourceAdapter.SearchResult search(OfferSourceAdapter.SearchRequest request);
    }
}
