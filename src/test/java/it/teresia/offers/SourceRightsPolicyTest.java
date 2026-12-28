package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SourceRightsPolicyTest {
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");

    private SourceRightsPolicy.Grant grant() {
        return new SourceRightsPolicy.Grant(
                SourceRightsPolicy.Status.APPROVED,
                SourceRightsPolicy.DataCategory.PRICE,
                "retailer-1",
                Set.of("FETCH", "DISPLAY"),
                Set.of("IT"),
                Set.of("PRIVATE_TEST"),
                true, true,
                "agreement://signed/123", "v1",
                Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2027-01-01T00:00:00Z"),
                "legal-reviewer", Instant.parse("2026-12-01T00:00:00Z"));
    }

    private SourceRightsPolicy.Request request() {
        return new SourceRightsPolicy.Request(SourceRightsPolicy.DataCategory.PRICE,
                "retailer-1", "it", "DISPLAY", "PRIVATE_TEST");
    }

    @Test void allowsOnlyWhenEveryScopeAndEvidenceMatches() {
        var decision = SourceRightsPolicy.evaluate(grant(), request(), NOW);
        assertTrue(decision.allowed());
        assertEquals("AUTHORIZED", decision.reason());
    }

    @Test void deniesWhenUpstreamRetailerRightsAreNotConfirmed() {
        var g = grant();
        var missingUpstream = new SourceRightsPolicy.Grant(g.status(), g.dataCategory(), g.retailerId(),
                g.permittedOperations(), g.territoryCodes(), g.permittedPurposes(),
                true, false, g.evidenceReference(), g.termsVersion(), g.validFrom(), g.validUntil(),
                g.reviewedBy(), g.reviewedAt());
        assertEquals("UPSTREAM_RIGHTS_UNCONFIRMED",
                SourceRightsPolicy.evaluate(missingUpstream, request(), NOW).reason());
    }

    @Test void deniesMissingOrNonApprovedGrant() {
        assertFalse(SourceRightsPolicy.evaluate(null, request(), NOW).allowed());
        var g = grant();
        var pending = new SourceRightsPolicy.Grant(SourceRightsPolicy.Status.PENDING, g.dataCategory(),
                g.retailerId(), g.permittedOperations(), g.territoryCodes(), g.permittedPurposes(),
                g.providerRightsConfirmed(), g.upstreamRightsConfirmed(), g.evidenceReference(),
                g.termsVersion(), g.validFrom(), g.validUntil(), g.reviewedBy(), g.reviewedAt());
        assertEquals("NOT_APPROVED", SourceRightsPolicy.evaluate(pending, request(), NOW).reason());
    }

    @Test void deniesExpiredGrant() {
        var g = grant();
        var expired = new SourceRightsPolicy.Grant(g.status(), g.dataCategory(), g.retailerId(),
                g.permittedOperations(), g.territoryCodes(), g.permittedPurposes(),
                g.providerRightsConfirmed(), g.upstreamRightsConfirmed(), g.evidenceReference(),
                g.termsVersion(), g.validFrom(), NOW, g.reviewedBy(), g.reviewedAt());
        assertEquals("EXPIRED", SourceRightsPolicy.evaluate(expired, request(), NOW).reason());
    }

    @Test void deniesPurposeOperationTerritoryAndRetailerMismatch() {
        var g = grant();
        assertEquals("PURPOSE_NOT_PERMITTED", SourceRightsPolicy.evaluate(g,
                new SourceRightsPolicy.Request(g.dataCategory(), g.retailerId(), "IT", "DISPLAY", "PUBLIC_APP"), NOW).reason());
        assertEquals("OPERATION_NOT_PERMITTED", SourceRightsPolicy.evaluate(g,
                new SourceRightsPolicy.Request(g.dataCategory(), g.retailerId(), "IT", "STORE", "PRIVATE_TEST"), NOW).reason());
        assertEquals("TERRITORY_NOT_COVERED", SourceRightsPolicy.evaluate(g,
                new SourceRightsPolicy.Request(g.dataCategory(), g.retailerId(), "CH", "DISPLAY", "PRIVATE_TEST"), NOW).reason());
        assertEquals("RETAILER_SCOPE_MISMATCH", SourceRightsPolicy.evaluate(g,
                new SourceRightsPolicy.Request(g.dataCategory(), "retailer-2", "IT", "DISPLAY", "PRIVATE_TEST"), NOW).reason());
    }

    @Test void deniesCategoryMismatchAndIncompleteEvidence() {
        var g = grant();
        assertEquals("DATA_CATEGORY_MISMATCH", SourceRightsPolicy.evaluate(g,
                new SourceRightsPolicy.Request(SourceRightsPolicy.DataCategory.PROMOTION,
                        g.retailerId(), "IT", "DISPLAY", "PRIVATE_TEST"), NOW).reason());
        var incomplete = new SourceRightsPolicy.Grant(g.status(), g.dataCategory(), g.retailerId(),
                g.permittedOperations(), g.territoryCodes(), g.permittedPurposes(),
                true, true, null, g.termsVersion(), g.validFrom(), g.validUntil(), g.reviewedBy(), g.reviewedAt());
        assertEquals("INCOMPLETE_EVIDENCE", SourceRightsPolicy.evaluate(incomplete, request(), NOW).reason());
    }
}
