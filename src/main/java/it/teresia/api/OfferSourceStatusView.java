package it.teresia.api;

import it.teresia.offers.OfferSearchOrchestrator;

import java.time.Instant;

/** REST-safe source diagnostics aligned with the public OpenAPI SourceStatus schema. */
public record OfferSourceStatusView(
        String sourceId,
        String name,
        String status,
        Instant checkedAt,
        Long latencyMs,
        int resultCount,
        String coverageNote) {

    public static OfferSourceStatusView from(OfferSearchOrchestrator.SourceStatus source) {
        if (source == null) {
            throw new IllegalArgumentException("Source status is required");
        }
        return new OfferSourceStatusView(
                source.sourceId(),
                source.name(),
                switch (source.state()) {
                    case SUCCESS -> "success";
                    case PARTIAL -> "partial";
                    case UNAVAILABLE -> "unavailable";
                    case NOT_AUTHORIZED -> "not_authorized";
                },
                source.checkedAt(),
                source.latencyMs(),
                source.resultCount(),
                source.coverageNote());
    }
}
