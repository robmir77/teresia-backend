package it.teresia.offers;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Calculates the reference-unit price from the package price and its declared
 * net quantity. Package price is never replaced: callers retain and display both.
 */
public final class UnitPriceNormalizer {
    private static final MathContext MC = MathContext.DECIMAL128;
    private static final Map<String, UnitDefinition> UNITS = Map.ofEntries(
            Map.entry("kg", new UnitDefinition("kg", BigDecimal.ONE, "€/kg")),
            Map.entry("g", new UnitDefinition("kg", new BigDecimal("1000"), "€/kg")),
            Map.entry("mg", new UnitDefinition("kg", new BigDecimal("1000000"), "€/kg")),
            Map.entry("l", new UnitDefinition("l", BigDecimal.ONE, "€/l")),
            Map.entry("cl", new UnitDefinition("l", new BigDecimal("100"), "€/l")),
            Map.entry("ml", new UnitDefinition("l", new BigDecimal("1000"), "€/l")),
            Map.entry("pz", new UnitDefinition("pz", BigDecimal.ONE, "€/pz")),
            Map.entry("pezzo", new UnitDefinition("pz", BigDecimal.ONE, "€/pz")),
            Map.entry("pezzi", new UnitDefinition("pz", BigDecimal.ONE, "€/pz")),
            Map.entry("m", new UnitDefinition("m", BigDecimal.ONE, "€/m")),
            Map.entry("cm", new UnitDefinition("m", new BigDecimal("100"), "€/m")),
            Map.entry("m2", new UnitDefinition("m²", BigDecimal.ONE, "€/m²")),
            Map.entry("m²", new UnitDefinition("m²", BigDecimal.ONE, "€/m²")),
            Map.entry("cm2", new UnitDefinition("m²", new BigDecimal("10000"), "€/m²")),
            Map.entry("cm²", new UnitDefinition("m²", new BigDecimal("10000"), "€/m²"))
    );

    private UnitPriceNormalizer() {}

    /**
     * Calculates the price per reference unit from a package price and its net content.
     * Examples: €2.00 / 500 g = €4.00/kg; €1.50 / 750 ml = €2.00/l.
     * Returns empty for missing, non-positive or unsupported quantities/units.
     */
    public static Optional<ComparableUnitPrice> fromPackage(
            BigDecimal packagePrice, BigDecimal netQuantity, String quantityUnit, String currency) {
        if (packagePrice == null || packagePrice.signum() < 0
                || netQuantity == null || netQuantity.signum() <= 0
                || quantityUnit == null || currency == null
                || !currency.matches("[A-Z]{3}")) {
            return Optional.empty();
        }
        UnitDefinition definition = UNITS.get(quantityUnit.trim().toLowerCase(Locale.ROOT));
        if (definition == null) return Optional.empty();

        BigDecimal referenceQuantity = netQuantity.divide(definition.factorToReference, MC);
        if (referenceQuantity.signum() <= 0) return Optional.empty();

        BigDecimal referencePrice = packagePrice.divide(referenceQuantity, MC);
        return Optional.of(new ComparableUnitPrice(
                referencePrice, definition.referenceUnit, definition.displayUnit, currency));
    }

    /**
     * Normalizes an already quoted price for an explicit denominator, e.g. €0.25/100g.
     * This is useful when a licensed source supplies the unit price separately.
     */
    public static Optional<ComparableUnitPrice> fromQuotedUnitPrice(
            BigDecimal quotedPrice, BigDecimal denominatorQuantity,
            String denominatorUnit, String currency) {
        return fromPackage(quotedPrice, denominatorQuantity, denominatorUnit, currency);
    }

    private record UnitDefinition(
            String referenceUnit, BigDecimal factorToReference, String displayUnit) {}

    public record ComparableUnitPrice(
            BigDecimal amountPerReferenceUnit,
            String referenceUnit,
            String displayUnit,
            String currency) {
        public ComparableUnitPrice {
            if (amountPerReferenceUnit == null || amountPerReferenceUnit.signum() < 0
                    || referenceUnit == null || referenceUnit.isBlank()
                    || displayUnit == null || displayUnit.isBlank()
                    || currency == null || !currency.matches("[A-Z]{3}")) {
                throw new IllegalArgumentException("A valid normalized price, unit and currency are required");
            }
        }

        public boolean isComparableWith(ComparableUnitPrice other) {
            return other != null
                    && referenceUnit.equals(other.referenceUnit)
                    && currency.equals(other.currency);
        }
    }
}
