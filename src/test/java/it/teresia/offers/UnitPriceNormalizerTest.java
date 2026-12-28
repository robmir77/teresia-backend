package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class UnitPriceNormalizerTest {
    @Test
    void calculatesReferencePriceFromPackagePriceForWeightAndLiquid() {
        var pack500g = UnitPriceNormalizer.fromPackage(
                new BigDecimal("2.00"), new BigDecimal("500"), "g", "EUR").orElseThrow();
        var pack750g = UnitPriceNormalizer.fromPackage(
                new BigDecimal("2.70"), new BigDecimal("750"), "g", "EUR").orElseThrow();
        var pack750ml = UnitPriceNormalizer.fromPackage(
                new BigDecimal("1.50"), new BigDecimal("750"), "ml", "EUR").orElseThrow();
        var oneLitre = UnitPriceNormalizer.fromPackage(
                new BigDecimal("2.00"), BigDecimal.ONE, "l", "EUR").orElseThrow();

        assertEquals(0, new BigDecimal("4.00").compareTo(pack500g.amountPerReferenceUnit()));
        assertEquals(0, new BigDecimal("3.60").compareTo(pack750g.amountPerReferenceUnit()));
        assertEquals(0, new BigDecimal("2.00").compareTo(pack750ml.amountPerReferenceUnit()));
        assertEquals(0, pack750ml.amountPerReferenceUnit().compareTo(oneLitre.amountPerReferenceUnit()));
        assertEquals("€/kg", pack500g.displayUnit());
        assertEquals("€/l", pack750ml.displayUnit());
    }

    @Test
    void supportsOtherExplicitReferenceUnits() {
        var pieces = UnitPriceNormalizer.fromPackage(
                new BigDecimal("3.00"), new BigDecimal("6"), "pz", "EUR").orElseThrow();
        var metres = UnitPriceNormalizer.fromPackage(
                new BigDecimal("5.00"), new BigDecimal("250"), "cm", "EUR").orElseThrow();
        var area = UnitPriceNormalizer.fromPackage(
                new BigDecimal("12.00"), new BigDecimal("2"), "m2", "EUR").orElseThrow();

        assertEquals(0, new BigDecimal("0.50").compareTo(pieces.amountPerReferenceUnit()));
        assertEquals(0, new BigDecimal("2.00").compareTo(metres.amountPerReferenceUnit()));
        assertEquals(0, new BigDecimal("6.00").compareTo(area.amountPerReferenceUnit()));
    }

    @Test
    void refusesMissingInvalidOrUnsupportedQuantities() {
        assertTrue(UnitPriceNormalizer.fromPackage(null, BigDecimal.ONE, "kg", "EUR").isEmpty());
        assertTrue(UnitPriceNormalizer.fromPackage(BigDecimal.ONE, BigDecimal.ZERO, "kg", "EUR").isEmpty());
        assertTrue(UnitPriceNormalizer.fromPackage(BigDecimal.ONE, new BigDecimal("-1"), "kg", "EUR").isEmpty());
        assertTrue(UnitPriceNormalizer.fromPackage(BigDecimal.ONE, BigDecimal.ONE, "confezione", "EUR").isEmpty());
        assertTrue(UnitPriceNormalizer.fromPackage(BigDecimal.ONE, BigDecimal.ONE, "kg", "EURO").isEmpty());
    }

    @Test
    void refusesComparisonsAcrossDifferentDimensionsOrCurrencies() {
        var mass = UnitPriceNormalizer.fromPackage(
                BigDecimal.ONE, BigDecimal.ONE, "kg", "EUR").orElseThrow();
        var liquid = UnitPriceNormalizer.fromPackage(
                BigDecimal.ONE, BigDecimal.ONE, "l", "EUR").orElseThrow();
        var foreignCurrency = UnitPriceNormalizer.fromPackage(
                BigDecimal.ONE, BigDecimal.ONE, "kg", "USD").orElseThrow();

        assertFalse(mass.isComparableWith(liquid));
        assertFalse(mass.isComparableWith(foreignCurrency));
        assertTrue(mass.isComparableWith(UnitPriceNormalizer.fromPackage(
                new BigDecimal("1000"), new BigDecimal("1000"), "g", "EUR").orElseThrow()));
    }
}
