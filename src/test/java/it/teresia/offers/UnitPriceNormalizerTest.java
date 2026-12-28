package it.teresia.offers;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class UnitPriceNormalizerTest {
    @Test
    void normalizesMetricMassAndVolumeToBaseUnits() {
        var per100g = UnitPriceNormalizer.normalize(new BigDecimal("0.25"), "100g").orElseThrow();
        var perKg = UnitPriceNormalizer.normalize(new BigDecimal("2.50"), "1kg").orElseThrow();
        var per100ml = UnitPriceNormalizer.normalize(new BigDecimal("0.149"), "100ml").orElseThrow();
        var perLitre = UnitPriceNormalizer.normalize(new BigDecimal("1.49"), "1l").orElseThrow();

        assertEquals(0, per100g.amountPerBaseUnit().compareTo(perKg.amountPerBaseUnit()));
        assertEquals("kg", per100g.baseUnit());
        assertEquals(0, per100ml.amountPerBaseUnit().compareTo(perLitre.amountPerBaseUnit()));
        assertEquals("l", per100ml.baseUnit());
    }

    @Test
    void keepsPiecePricesSeparateFromMassAndVolume() {
        var piece = UnitPriceNormalizer.normalize(new BigDecimal("2.00"), "1 pezzo").orElseThrow();
        var mass = UnitPriceNormalizer.normalize(new BigDecimal("2.00"), "1kg").orElseThrow();
        assertTrue(piece.isComparableWith(
                UnitPriceNormalizer.normalize(new BigDecimal("4.00"), "2pz").orElseThrow()));
        assertFalse(piece.isComparableWith(mass));
    }

    @Test
    void refusesMissingInvalidOrAmbiguousUnits() {
        assertTrue(UnitPriceNormalizer.normalize(null, "1kg").isEmpty());
        assertTrue(UnitPriceNormalizer.normalize(new BigDecimal("-1"), "1kg").isEmpty());
        assertTrue(UnitPriceNormalizer.normalize(new BigDecimal("1"), "confezione").isEmpty());
        assertTrue(UnitPriceNormalizer.normalize(new BigDecimal("1"), "0g").isEmpty());
        assertTrue(UnitPriceNormalizer.normalize(new BigDecimal("1"), null).isEmpty());
    }
}
