package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductIdentityMatcherTest {

    @Test
    void identicalGtinIsAnExactMatch() {
        var result = ProductIdentityMatcher.compare(
                product("8001234567897", "Latte intero", "Marca A", "1", "l"),
                product("8001234567897", "Latte UHT 1 litro", "Marca B", "1", "l"));

        assertEquals(ProductIdentityMatcher.MatchType.EXACT_GTIN, result.type());
        assertTrue(result.matched());
    }

    @Test
    void conflictingGtinNeverFallsBackToTextAttributes() {
        var result = ProductIdentityMatcher.compare(
                product("8001234567897", "Latte intero", "Marca A", "1", "l"),
                product("8001234567880", "Latte intero", "Marca A", "1", "l"));

        assertEquals(ProductIdentityMatcher.MatchType.CONFLICT, result.type());
        assertFalse(result.matched());
    }

    @Test
    void equivalentNameBrandAndNormalizedPackageCanMatchWithoutGtin() {
        var result = ProductIdentityMatcher.compare(
                product(null, "Caffè macinato", "Caffè Buono", "500", "g"),
                product(null, "CAFFE' MACINATO", "Caffe Buono", "0.5", "kg"));

        assertEquals(ProductIdentityMatcher.MatchType.STRONG_ATTRIBUTES, result.type());
        assertTrue(result.matched());
    }

    @Test
    void differentBrandOrPackageIsNeverAnAutomaticMatch() {
        var brandConflict = ProductIdentityMatcher.compare(
                product(null, "Latte intero", "Marca A", "1", "l"),
                product(null, "Latte intero", "Marca B", "1", "l"));
        var sizeConflict = ProductIdentityMatcher.compare(
                product(null, "Latte intero", "Marca A", "1", "l"),
                product(null, "Latte intero", "Marca A", "500", "ml"));

        assertEquals(ProductIdentityMatcher.MatchType.CONFLICT, brandConflict.type());
        assertEquals(ProductIdentityMatcher.MatchType.CONFLICT, sizeConflict.type());
    }

    @Test
    void nameOnlySimilarityIsNotEnoughToMergeProducts() {
        var result = ProductIdentityMatcher.compare(
                product(null, "Latte intero", null, null, null),
                product(null, "Latte intero", null, null, null));

        assertEquals(ProductIdentityMatcher.MatchType.INSUFFICIENT_DATA, result.type());
        assertFalse(result.matched());
    }

    @Test
    void invalidGtinCheckDigitIsRejectedRatherThanIgnored() {
        var result = ProductIdentityMatcher.compare(
                product("8001234567890", "Latte intero", "Marca A", "1", "l"),
                product(null, "Latte intero", "Marca A", "1", "l"));

        assertEquals(ProductIdentityMatcher.MatchType.INVALID_DATA, result.type());
    }

    @Test
    void invalidGtinIsRejectedRatherThanIgnored() {
        var result = ProductIdentityMatcher.compare(
                product("not-an-ean", "Latte intero", "Marca A", "1", "l"),
                product(null, "Latte intero", "Marca A", "1", "l"));

        assertEquals(ProductIdentityMatcher.MatchType.INVALID_DATA, result.type());
    }

    private static ProductIdentityMatcher.ProductIdentity product(
            String gtin, String name, String brand, String quantity, String unit) {
        return new ProductIdentityMatcher.ProductIdentity(
                gtin, name, brand,
                quantity == null ? null : new BigDecimal(quantity),
                unit);
    }
}
