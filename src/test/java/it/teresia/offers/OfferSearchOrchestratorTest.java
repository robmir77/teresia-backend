package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OfferSearchOrchestratorTest {

    @Test
    void disabledGateNeverInvokesConfiguredAuthorizedAdapter() {
        AtomicInteger calls = new AtomicInteger();
        OfferSourceAdapter adapter = adapter("source-a", true, true, request -> {
            calls.incrementAndGet();
            return result("source-a", true);
        });

        var outcome = new OfferSearchOrchestrator(List.of(adapter), false).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(0, calls.get());
        assertNull(outcome.checkedAt());
    }

    @Test
    void skipsAdaptersWithoutDownstreamAuthorization() {
        AtomicInteger calls = new AtomicInteger();
        OfferSourceAdapter adapter = adapter("source-a", true, false, request -> {
            calls.incrementAndGet();
            return result("source-a", true);
        });

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
        assertEquals(0, calls.get());
    }

    @Test
    void reportsPartialWhenAnAuthorizedSourceFails() {
        OfferSourceAdapter successful = adapter("source-a", true, true, request -> result("source-a", true));
        OfferSourceAdapter failing = adapter("source-b", true, true, request -> {
            throw new IllegalStateException("source unavailable");
        });

        var outcome = new OfferSearchOrchestrator(List.of(successful, failing), true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.PARTIAL, outcome.status());
        assertEquals(List.of("source-a"), outcome.successfulSourceIds());
        assertEquals(Instant.parse("2026-12-28T07:30:00Z"), outcome.checkedAt());
    }

    @Test
    void rejectsResponseWithMismatchedSourceIdentity() {
        OfferSourceAdapter adapter = adapter("source-a", true, true,
                request -> result("unexpected-source", true));

        var outcome = new OfferSearchOrchestrator(List.of(adapter), true).search(request());

        assertEquals(OfferSearchOrchestrator.SearchStatus.UNAVAILABLE, outcome.status());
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
