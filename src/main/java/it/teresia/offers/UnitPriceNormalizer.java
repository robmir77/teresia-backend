package it.teresia.offers;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts explicitly stated unit prices to comparable base units.
 * Unknown or ambiguous units are deliberately not comparable.
 */
public final class UnitPriceNormalizer {
    private static final Pattern UNIT = Pattern.compile(
            "^\\s*(\\d+(?:[.,]\\d+)?)\\s*(kg|g|l|ml|pz|pezzo|pezzi)\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final MathContext MC = MathContext.DECIMAL128;
    private static final Map<String, BigDecimal> FACTORS = Map.of(
            "kg", BigDecimal.ONE,
            "g", new BigDecimal("1000"),
            "l", BigDecimal.ONE,
            "ml", new BigDecimal("1000"),
            "pz", BigDecimal.ONE,
            "pezzo", BigDecimal.ONE,
            "pezzi", BigDecimal.ONE);

    private UnitPriceNormalizer() {}

    /**
     * @param price amount charged for the quantity/unit label, e.g. 0.149 EUR per 100ml
     * @param unitLabel explicit denominator, e.g. "100ml", "1kg", "1 pezzo"
     * @return normalized price per kg, litre or piece; empty for missing/ambiguous data
     */
    public static java.util.Optional<ComparableUnitPrice> normalize(
            BigDecimal price, String unitLabel) {
        if (price == null || price.signum() < 0 || unitLabel == null) {
            return java.util.Optional.empty();
        }
        Matcher matcher = UNIT.matcher(unitLabel);
        if (!matcher.matches()) {
            return java.util.Optional.empty();
        }
        BigDecimal quantity = new BigDecimal(matcher.group(1).replace(',', '.'));
        if (quantity.signum() <= 0) {
            return java.util.Optional.empty();
        }

        String unit = matcher.group(2).toLowerCase(Locale.ROOT);
        String baseUnit;
        if (unit.equals("kg") || unit.equals("g")) baseUnit = "kg";
        else if (unit.equals("l") || unit.equals("ml")) baseUnit = "l";
        else baseUnit = "piece";

        BigDecimal baseQuantity = quantity.divide(FACTORS.get(unit), MC);
        BigDecimal normalized = price.divide(baseQuantity, MC);
        return java.util.Optional.of(new ComparableUnitPrice(normalized, baseUnit));
    }

    public record ComparableUnitPrice(BigDecimal amountPerBaseUnit, String baseUnit) {
        public ComparableUnitPrice {
            if (amountPerBaseUnit == null || amountPerBaseUnit.signum() < 0
                    || baseUnit == null || baseUnit.isBlank()) {
                throw new IllegalArgumentException("A non-negative amount and base unit are required");
            }
        }

        public boolean isComparableWith(ComparableUnitPrice other) {
            return other != null && baseUnit.equals(other.baseUnit);
        }
    }
}
