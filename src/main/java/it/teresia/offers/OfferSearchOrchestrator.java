package it.teresia.offers;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates provider-neutral live offer adapters without persisting payloads.
 * The deployment gate is checked before any adapter is invoked.
 */
public final class OfferSearchOrchestrator {

    private final List<OfferSourceAdapter> adapters;
    private final boolean liveSourcesEnabled;

    public OfferSearchOrchestrator(List<OfferSourceAdapter> adapters, boolean liveSourcesEnabled) {
        this.adapters = adapters == null ? List.of() : List.copyOf(adapters);
        this.liveSourcesEnabled = liveSourcesEnabled;
    }

    public SearchOutcome search(OfferSourceAdapter.SearchRequest request) {
        if (!liveSourcesEnabled) {
            return SearchOutcome.unavailable();
        }

        List<OfferSourceAdapter> eligible = adapters.stream()
                .filter(OfferSourceAdapter::isConfigured)
                .filter(OfferSourceAdapter::isAuthorizedForDownstreamUse)
                .toList();

        if (eligible.isEmpty()) {
            return SearchOutcome.unavailable();
        }

        List<OfferSourceAdapter.SearchResult> successful = new ArrayList<>();
        int failedSources = 0;
        for (OfferSourceAdapter adapter : eligible) {
            try {
                OfferSourceAdapter.SearchResult result = adapter.search(request);
                if (result == null || result.checkedAt() == null
                        || result.sourceId() == null
                        || !adapter.sourceId().equals(result.sourceId())) {
                    failedSources++;
                    continue;
                }
                successful.add(result);
            } catch (RuntimeException exception) {
                // A source failure must not discard successful responses from other licensed sources.
                failedSources++;
            }
        }

        if (successful.isEmpty()) {
            return SearchOutcome.unavailable();
        }

        List<OfferSourceAdapter.Offer> offers = successful.stream()
                .flatMap(result -> result.offers().stream())
                .toList();
        boolean partial = failedSources > 0 || successful.stream().anyMatch(result -> !result.complete());
        Instant checkedAt = successful.stream()
                .map(OfferSourceAdapter.SearchResult::checkedAt)
                .min(Instant::compareTo)
                .orElseThrow();

        return new SearchOutcome(
                partial ? SearchStatus.PARTIAL : SearchStatus.AVAILABLE,
                checkedAt,
                offers,
                successful.stream().map(OfferSourceAdapter.SearchResult::sourceId).toList());
    }

    public enum SearchStatus {
        UNAVAILABLE,
        AVAILABLE,
        PARTIAL
    }

    public record SearchOutcome(
            SearchStatus status,
            Instant checkedAt,
            List<OfferSourceAdapter.Offer> offers,
            List<String> successfulSourceIds) {
        public SearchOutcome {
            offers = offers == null ? List.of() : List.copyOf(offers);
            successfulSourceIds = successfulSourceIds == null ? List.of() : List.copyOf(successfulSourceIds);
        }

        private static SearchOutcome unavailable() {
            return new SearchOutcome(SearchStatus.UNAVAILABLE, null, List.of(), List.of());
        }
    }
}
