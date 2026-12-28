package it.teresia.offers;

/** Runtime authorization boundary. Implementations must fail closed on missing or ambiguous rights. */
@FunctionalInterface
public interface SourceRightsChecker {
    boolean isAuthorizedForPriceSearch(String sourceKey, OfferSourceAdapter.SearchRequest request);
}
