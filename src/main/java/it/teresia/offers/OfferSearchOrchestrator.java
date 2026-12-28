package it.teresia.offers;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates provider-neutral live offer adapters without persisting payloads.
 * The deployment gate is checked before any adapter is inspected or invoked.
 */
public final class OfferSearchOrchestrator {
    private final List<OfferSourceAdapter> adapters;
    private final boolean liveSourcesEnabled;
    private final SourceRightsChecker rightsChecker;

    public OfferSearchOrchestrator(List<OfferSourceAdapter> adapters, boolean liveSourcesEnabled,
                                   SourceRightsChecker rightsChecker) {
        this.adapters = adapters == null ? List.of() : List.copyOf(adapters);
        this.liveSourcesEnabled = liveSourcesEnabled;
        this.rightsChecker = rightsChecker == null ? (sourceKey, request) -> false : rightsChecker;
    }

    public SearchOutcome search(OfferSourceAdapter.SearchRequest request) {
        if (!liveSourcesEnabled) return SearchOutcome.unavailable();

        List<OfferSourceAdapter.SearchResult> successful = new ArrayList<>();
        List<SourceStatus> sourceStatuses = new ArrayList<>();
        for (OfferSourceAdapter adapter : adapters) {
            String sourceId = safeSourceId(adapter);
            if (!adapter.isConfigured()) {
                sourceStatuses.add(new SourceStatus(sourceId, sourceId, SourceState.UNAVAILABLE,
                        null, null, 0, "Fonte non configurata"));
                continue;
            }
            String adapterRetailerScope = adapter.authorizationRetailerKey();
            if (adapterRetailerScope != null && !adapterRetailerScope.isBlank()
                    && request.retailerKeys() != null && !request.retailerKeys().isEmpty()
                    && !request.retailerKeys().contains(adapterRetailerScope)) {
                sourceStatuses.add(new SourceStatus(sourceId, sourceId, SourceState.UNAVAILABLE,
                        null, null, 0, "Fonte esclusa dal filtro insegna"));
                continue;
            }
            OfferSourceAdapter.SearchRequest authorizationRequest = request;
            if (adapterRetailerScope != null && !adapterRetailerScope.isBlank()
                    && (request.retailerKeys() == null || request.retailerKeys().isEmpty())) {
                authorizationRequest = new OfferSourceAdapter.SearchRequest(request.query(),
                        request.latitude(), request.longitude(), request.radiusKm(),
                        List.of(adapterRetailerScope), request.limit());
            }
            if (!adapter.isAuthorizedForDownstreamUse()
                    || !rightsChecker.isAuthorizedForPriceSearch(sourceId, authorizationRequest)) {
                sourceStatuses.add(new SourceStatus(sourceId, sourceId, SourceState.NOT_AUTHORIZED,
                        null, null, 0, "Diritti downstream non verificati"));
                continue;
            }
            long startedAt = System.nanoTime();
            try {
                OfferSourceAdapter.SearchResult result = adapter.search(request);
                long latencyMs = elapsedMillis(startedAt);
                if (result == null || result.checkedAt() == null
                        || result.sourceId() == null || !sourceId.equals(result.sourceId())) {
                    sourceStatuses.add(new SourceStatus(sourceId, sourceId, SourceState.UNAVAILABLE,
                            null, latencyMs, 0, "Risposta fonte non valida"));
                    continue;
                }
                successful.add(result);
                SourceState state = result.complete() ? SourceState.SUCCESS : SourceState.PARTIAL;
                sourceStatuses.add(new SourceStatus(sourceId,
                        result.sourceName() == null || result.sourceName().isBlank() ? sourceId : result.sourceName(),
                        state, result.checkedAt(), latencyMs, result.offers().size(), null));
            } catch (RuntimeException exception) {
                sourceStatuses.add(new SourceStatus(sourceId, sourceId, SourceState.UNAVAILABLE,
                        null, elapsedMillis(startedAt), 0, "Fonte temporaneamente non disponibile"));
            }
        }

        if (successful.isEmpty()) {
            return new SearchOutcome(SearchStatus.UNAVAILABLE, null, List.of(), List.of(), sourceStatuses, List.of());
        }

        List<SourcedOffer> sourcedOffers = successful.stream()
                .flatMap(result -> result.offers().stream()
                        .map(offer -> new SourcedOffer(result.sourceId(), result.sourceName(), result.checkedAt(), offer)))
                .toList();
        List<OfferSourceAdapter.Offer> offers = sourcedOffers.stream().map(SourcedOffer::offer).toList();
        boolean partial = sourceStatuses.stream().anyMatch(status ->
                status.state() == SourceState.PARTIAL
                        || status.state() == SourceState.UNAVAILABLE
                        || status.state() == SourceState.NOT_AUTHORIZED);
        Instant checkedAt = successful.stream()
                .map(OfferSourceAdapter.SearchResult::checkedAt)
                .min(Instant::compareTo)
                .orElseThrow();

        return new SearchOutcome(
                partial ? SearchStatus.PARTIAL : SearchStatus.AVAILABLE,
                checkedAt,
                offers,
                successful.stream().map(OfferSourceAdapter.SearchResult::sourceId).toList(),
                sourceStatuses,
                sourcedOffers);
    }

    private static String safeSourceId(OfferSourceAdapter adapter) {
        String id = adapter.sourceId();
        return id == null || id.isBlank() ? "unknown" : id;
    }

    private static long elapsedMillis(long startedAt) {
        return Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
    }

    public enum SearchStatus { UNAVAILABLE, AVAILABLE, PARTIAL }
    public enum SourceState { SUCCESS, PARTIAL, UNAVAILABLE, NOT_AUTHORIZED }

    public record SourceStatus(String sourceId, String name, SourceState state, Instant checkedAt,
                               Long latencyMs, int resultCount, String coverageNote) {}

    /** Keeps the provider identity attached to each offer through aggregation. */
    public record SourcedOffer(String sourceId, String sourceName, Instant checkedAt,
                               OfferSourceAdapter.Offer offer) {}

    public record SearchOutcome(SearchStatus status, Instant checkedAt,
                                List<OfferSourceAdapter.Offer> offers,
                                List<String> successfulSourceIds,
                                List<SourceStatus> sourceStatuses,
                                List<SourcedOffer> sourcedOffers) {
        public SearchOutcome {
            offers = offers == null ? List.of() : List.copyOf(offers);
            successfulSourceIds = successfulSourceIds == null ? List.of() : List.copyOf(successfulSourceIds);
            sourceStatuses = sourceStatuses == null ? List.of() : List.copyOf(sourceStatuses);
            sourcedOffers = sourcedOffers == null ? List.of() : List.copyOf(sourcedOffers);
        }
        private static SearchOutcome unavailable() {
            return new SearchOutcome(SearchStatus.UNAVAILABLE, null, List.of(), List.of(), List.of(), List.of());
        }
    }
}
