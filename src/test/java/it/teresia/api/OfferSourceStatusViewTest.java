package it.teresia.api;

import it.teresia.offers.OfferSearchOrchestrator;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OfferSourceStatusViewTest {

    @Test
    void mapsSuccessfulSourceDiagnosticsToOpenApiShape() {
        var checkedAt = Instant.parse("2026-12-28T08:30:00Z");
        var source = new OfferSearchOrchestrator.SourceStatus(
                "qpoint-flyer", "QPoint FLYER",
                OfferSearchOrchestrator.SourceState.SUCCESS,
                checkedAt, 125L, 7, null);

        var view = OfferSourceStatusView.from(source);

        assertEquals("qpoint-flyer", view.sourceId());
        assertEquals("QPoint FLYER", view.name());
        assertEquals("success", view.status());
        assertEquals(checkedAt, view.checkedAt());
        assertEquals(125L, view.latencyMs());
        assertEquals(7, view.resultCount());
        assertNull(view.coverageNote());
    }

    @Test
    void mapsUnauthorizedAndUnavailableStatesToContractValues() {
        var unauthorized = OfferSourceStatusView.from(new OfferSearchOrchestrator.SourceStatus(
                "source-a", "Source A", OfferSearchOrchestrator.SourceState.NOT_AUTHORIZED,
                null, null, 0, "Rights pending"));
        var unavailable = OfferSourceStatusView.from(new OfferSearchOrchestrator.SourceStatus(
                "source-b", "Source B", OfferSearchOrchestrator.SourceState.UNAVAILABLE,
                null, 8L, 0, "Not configured"));

        assertEquals("not_authorized", unauthorized.status());
        assertEquals("unavailable", unavailable.status());
    }
}
