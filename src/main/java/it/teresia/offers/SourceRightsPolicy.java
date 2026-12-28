package it.teresia.offers;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/**
 * Fail-closed policy evaluator for granular source rights.
 * A provider's own API terms never substitute for upstream retailer rights.
 */
public final class SourceRightsPolicy {
    private SourceRightsPolicy() {}

    public static Decision evaluate(Grant grant, Request request, Instant now) {
        if (grant == null || request == null || now == null) return Decision.deny("MISSING_CONTEXT");
        if (grant.status() != Status.APPROVED) return Decision.deny("NOT_APPROVED");
        if (!grant.providerRightsConfirmed()) return Decision.deny("PROVIDER_RIGHTS_UNCONFIRMED");
        if (!grant.upstreamRightsConfirmed()) return Decision.deny("UPSTREAM_RIGHTS_UNCONFIRMED");
        if (blank(grant.evidenceReference()) || blank(grant.termsVersion())
                || blank(grant.reviewedBy()) || grant.reviewedAt() == null) {
            return Decision.deny("INCOMPLETE_EVIDENCE");
        }
        if (grant.validFrom() != null && now.isBefore(grant.validFrom())) return Decision.deny("NOT_YET_VALID");
        if (grant.validUntil() != null && !now.isBefore(grant.validUntil())) return Decision.deny("EXPIRED");
        if (grant.dataCategory() != request.dataCategory()) return Decision.deny("DATA_CATEGORY_MISMATCH");
        if (!containsIgnoreCase(grant.territoryCodes(), request.territoryCode())) return Decision.deny("TERRITORY_NOT_COVERED");
        if (!grant.permittedOperations().contains(request.operation())) return Decision.deny("OPERATION_NOT_PERMITTED");
        if (!grant.permittedPurposes().contains(request.purpose())) return Decision.deny("PURPOSE_NOT_PERMITTED");
        if (grant.retailerId() != null && !grant.retailerId().equals(request.retailerId())) {
            return Decision.deny("RETAILER_SCOPE_MISMATCH");
        }
        return new Decision(true, "AUTHORIZED");
    }

    private static boolean containsIgnoreCase(Set<String> values, String expected) {
        if (values == null || blank(expected)) return false;
        String normalized = expected.trim().toUpperCase(Locale.ROOT);
        return values.stream().anyMatch(value -> value != null && value.trim().toUpperCase(Locale.ROOT).equals(normalized));
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    public enum Status { PENDING, APPROVED, REJECTED, SUSPENDED, EXPIRED }
    public enum DataCategory { STORE_CATALOG, PRODUCT_CATALOG, PRICE, PROMOTION, PRODUCT_IMAGE, RETAILER_LOGO, STORE_IMAGE }

    public record Grant(Status status, DataCategory dataCategory, String retailerId,
                        Set<String> permittedOperations, Set<String> territoryCodes,
                        Set<String> permittedPurposes, boolean providerRightsConfirmed,
                        boolean upstreamRightsConfirmed, String evidenceReference,
                        String termsVersion, Instant validFrom, Instant validUntil,
                        String reviewedBy, Instant reviewedAt) {
        public Grant {
            permittedOperations = permittedOperations == null ? Set.of() : Set.copyOf(permittedOperations);
            territoryCodes = territoryCodes == null ? Set.of() : Set.copyOf(territoryCodes);
            permittedPurposes = permittedPurposes == null ? Set.of() : Set.copyOf(permittedPurposes);
        }
    }

    public record Request(DataCategory dataCategory, String retailerId, String territoryCode,
                          String operation, String purpose) {}

    public record Decision(boolean allowed, String reason) {
        private static Decision deny(String reason) { return new Decision(false, reason); }
    }
}
