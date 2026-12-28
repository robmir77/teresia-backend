package it.teresia.api;

import it.teresia.offers.OfferSearchOrchestrator;
import it.teresia.offers.OfferSourceAdapter;
import it.teresia.offers.SourceRightsChecker;
import it.teresia.stores.StoreCatalogRepository;
import it.teresia.stores.StoreSummary;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@ApplicationScoped
public class OfferMapSearchService {
    @Inject
    StoreCatalogRepository storeRepository;

    private final List<OfferSourceAdapter> adapters;
    private final boolean liveSourcesEnabled;
    private final SourceRightsChecker rightsChecker;

    @Inject
    public OfferMapSearchService(
            Instance<OfferSourceAdapter> adapters,
            @ConfigProperty(name = "teresia.sources.live.enabled", defaultValue = "false") boolean liveSourcesEnabled,
            SourceRightsChecker rightsChecker) {
        this.adapters = adapters.stream().toList();
        this.liveSourcesEnabled = liveSourcesEnabled;
        this.rightsChecker = rightsChecker;
    }

    /** Package-private constructor keeps focused service tests independent of database rights rows. */
    OfferMapSearchService(List<OfferSourceAdapter> adapters, boolean liveSourcesEnabled,
                          StoreCatalogRepository storeRepository) {
        this(adapters, liveSourcesEnabled, storeRepository, (sourceKey, request) -> true);
    }

    OfferMapSearchService(List<OfferSourceAdapter> adapters, boolean liveSourcesEnabled,
                          StoreCatalogRepository storeRepository, SourceRightsChecker rightsChecker) {
        this.adapters = adapters == null ? List.of() : List.copyOf(adapters);
        this.liveSourcesEnabled = liveSourcesEnabled;
        this.storeRepository = storeRepository;
        this.rightsChecker = rightsChecker == null ? (sourceKey, request) -> false : rightsChecker;
    }

    public SearchResult search(OfferSourceAdapter.SearchRequest request, String sort) {
        OfferSearchOrchestrator.SearchOutcome outcome =
                new OfferSearchOrchestrator(adapters, liveSourcesEnabled, rightsChecker).search(request);
        List<OfferSourceStatusView> sources = outcome.sourceStatuses().stream()
                .map(OfferSourceStatusView::from).toList();
        if (outcome.status() == OfferSearchOrchestrator.SearchStatus.UNAVAILABLE) {
            return new SearchResult(null, sources, true);
        }

        Map<String, OfferSearchOrchestrator.SourceStatus> sourceById = outcome.sourceStatuses().stream()
                .collect(Collectors.toMap(OfferSearchOrchestrator.SourceStatus::sourceId,
                        Function.identity(), (first, ignored) -> first));
        List<MapOfferResult> results = new ArrayList<>();
        boolean excluded = false;

        for (OfferSearchOrchestrator.SourcedOffer sourced : outcome.sourcedOffers()) {
            OfferSourceAdapter.Offer offer = sourced.offer();
            OfferSearchOrchestrator.SourceStatus sourceStatus = sourceById.get(sourced.sourceId());
            if (sourceStatus == null || (sourceStatus.state() != OfferSearchOrchestrator.SourceState.SUCCESS
                    && sourceStatus.state() != OfferSearchOrchestrator.SourceState.PARTIAL)) {
                excluded = true;
                continue;
            }
            if (offer.storeId() == null || offer.storeId().isBlank()
                    || (request.retailerKeys() != null && !request.retailerKeys().isEmpty()
                    && !request.retailerKeys().contains(offer.retailerKey()))) {
                excluded = true;
                continue;
            }
            final UUID storeId;
            try {
                storeId = UUID.fromString(offer.storeId());
            } catch (IllegalArgumentException invalidStoreId) {
                excluded = true;
                continue;
            }
            var store = storeRepository.findVerifiedOfferStore(
                    storeId, offer.retailerKey(), request.latitude(), request.longitude(), request.radiusKm());
            if (store.isEmpty()) {
                excluded = true;
                continue;
            }
            results.add(toResult(sourced, store.get()));
        }

        results.sort(comparator(sort));
        if (results.size() > request.limit()) {
            results = new ArrayList<>(results.subList(0, request.limit()));
        }
        boolean partial = outcome.status() == OfferSearchOrchestrator.SearchStatus.PARTIAL || excluded;
        LiveMapResponse response = new LiveMapResponse(
                UUID.randomUUID(),
                outcome.checkedAt(),
                new QueryView(request.query(), null),
                sort,
                List.copyOf(results),
                sources,
                partial ? "partial" : "complete");
        return new SearchResult(response, sources, false);
    }

    private static MapOfferResult toResult(OfferSearchOrchestrator.SourcedOffer sourced, StoreSummary store) {
        OfferSourceAdapter.Offer offer = sourced.offer();
        List<String> conditions = offer.conditions() == null || offer.conditions().isBlank()
                ? List.of() : List.of(offer.conditions());
        String comparisonStatus = offer.normalizedUnitPrice().isEmpty()
                ? "unknown"
                : (offer.loyaltyRequired() || !conditions.isEmpty() ? "conditional" : "comparable");
        Instant checkedAt = sourced.checkedAt();
        return new MapOfferResult(
                store,
                new ProductView(offer.productName(), offer.brand(), null,
                        offer.packageQuantity(), offer.packageUnit()),
                OfferPriceView.from(offer),
                new ValidityView(toDate(offer.validFrom()), toDate(offer.validUntil()), conditions),
                new SourceView(sourced.sourceId(),
                        sourced.sourceName() == null || sourced.sourceName().isBlank()
                                ? sourced.sourceId() : sourced.sourceName(),
                        offer.sourceUrl()),
                checkedAt,
                null,
                store.distanceMeters(),
                store.distanceType(),
                comparisonStatus,
                null);
    }

    private static LocalDate toDate(Instant instant) {
        return instant == null ? null : instant.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static Comparator<MapOfferResult> comparator(String sort) {
        Comparator<MapOfferResult> byPrice = Comparator
                .comparing((MapOfferResult r) -> r.price().currency(), Comparator.nullsLast(String::compareTo))
                .thenComparing(r -> r.price().amount(), Comparator.nullsLast(java.math.BigDecimal::compareTo));
        Comparator<MapOfferResult> byUnitPrice = Comparator
                .comparing((MapOfferResult r) -> r.price().unit(), Comparator.nullsLast(String::compareTo))
                .thenComparing(r -> r.price().currency(), Comparator.nullsLast(String::compareTo))
                .thenComparing(r -> r.price().unitAmount(),
                        Comparator.nullsLast(java.math.BigDecimal::compareTo));
        Comparator<MapOfferResult> byDistance = Comparator
                .comparing(MapOfferResult::distanceMeters, Comparator.nullsLast(Long::compareTo));
        return switch (sort) {
            case "unitPrice" -> byUnitPrice.thenComparing(byDistance);
            case "distance" -> byDistance.thenComparing(byPrice);
            default -> byPrice.thenComparing(byDistance);
        };
    }

    public record SearchResult(LiveMapResponse response, List<OfferSourceStatusView> sources, boolean unavailable) {
        public SearchResult {
            sources = sources == null ? List.of() : List.copyOf(sources);
        }
    }

    public record LiveMapResponse(UUID requestId, Instant checkedAt, QueryView query, String sort,
                                  List<MapOfferResult> results, List<OfferSourceStatusView> sources,
                                  String completeness) {}
    public record QueryView(String text, String resolvedProduct) {}
    public record ProductView(String name, String brand, String variant,
                              java.math.BigDecimal packageQuantity, String packageUnit) {}
    public record ValidityView(LocalDate from, LocalDate to, List<String> conditions) {}
    public record SourceView(String id, String name, String url) {}
    public record MapOfferResult(StoreSummary store, ProductView product, OfferPriceView price,
                                 ValidityView validity, SourceView source, Instant checkedAt,
                                 Instant sourceUpdatedAt, Long distanceMeters, String distanceType,
                                 String comparisonStatus, String exclusionReason) {}
}
