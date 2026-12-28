package it.teresia.api;

import java.time.Instant;
import java.util.List;

/** 503 response with safe per-source diagnostics; never contains provider payloads. */
public record OfferSearchUnavailable(
        String code,
        String message,
        String requestId,
        Instant occurredAt,
        List<OfferSourceStatusView> sources) {
    public OfferSearchUnavailable {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
