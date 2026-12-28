package it.teresia.offers;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Conservative identity matching for products arriving from different retailer
 * catalogues. This class never performs fuzzy matching and never persists data.
 */
public final class ProductIdentityMatcher {
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^\\p{Alnum}]+");
    private static final Map<String, UnitFactor> UNIT_FACTORS = Map.ofEntries(
            Map.entry("kg", new UnitFactor("g", new BigDecimal("1000"))),
            Map.entry("g", new UnitFactor("g", BigDecimal.ONE)),
            Map.entry("mg", new UnitFactor("g", new BigDecimal("0.001"))),
            Map.entry("l", new UnitFactor("ml", new BigDecimal("1000"))),
            Map.entry("lt", new UnitFactor("ml", new BigDecimal("1000"))),
            Map.entry("cl", new UnitFactor("ml", new BigDecimal("10"))),
            Map.entry("ml", new UnitFactor("ml", BigDecimal.ONE)),
            Map.entry("pz", new UnitFactor("pz", BigDecimal.ONE)),
            Map.entry("pezzo", new UnitFactor("pz", BigDecimal.ONE)),
            Map.entry("pezzi", new UnitFactor("pz", BigDecimal.ONE)),
            Map.entry("m", new UnitFactor("cm", new BigDecimal("100"))),
            Map.entry("cm", new UnitFactor("cm", BigDecimal.ONE)),
            Map.entry("m2", new UnitFactor("cm2", new BigDecimal("10000"))),
            Map.entry("m²", new UnitFactor("cm2", new BigDecimal("10000"))),
            Map.entry("cm2", new UnitFactor("cm2", BigDecimal.ONE)),
            Map.entry("cm²", new UnitFactor("cm2", BigDecimal.ONE))
    );

    private ProductIdentityMatcher() {}

    public static MatchResult compare(ProductIdentity left, ProductIdentity right) {
        if (left == null || right == null) {
            return new MatchResult(MatchType.INSUFFICIENT_DATA, "Identità prodotto mancante");
        }

        boolean leftHasGtin = hasText(left.gtin());
        boolean rightHasGtin = hasText(right.gtin());
        String leftGtin = normalizeGtin(left.gtin());
        String rightGtin = normalizeGtin(right.gtin());

        if ((leftHasGtin && leftGtin == null) || (rightHasGtin && rightGtin == null)) {
            return new MatchResult(MatchType.INVALID_DATA, "GTIN/EAN non valido");
        }
        if (leftGtin != null && rightGtin != null) {
            return leftGtin.equals(rightGtin)
                    ? new MatchResult(MatchType.EXACT_GTIN, "GTIN/EAN identico")
                    : new MatchResult(MatchType.CONFLICT, "GTIN/EAN differenti");
        }

        String leftName = normalizeText(left.name());
        String rightName = normalizeText(right.name());
        if (leftName == null || rightName == null) {
            return new MatchResult(MatchType.INSUFFICIENT_DATA, "Nome prodotto mancante");
        }
        if (!leftName.equals(rightName)) {
            return new MatchResult(MatchType.NO_MATCH, "Nomi prodotto differenti");
        }

        String leftBrand = normalizeText(left.brand());
        String rightBrand = normalizeText(right.brand());
        if (leftBrand == null || rightBrand == null) {
            return new MatchResult(MatchType.INSUFFICIENT_DATA, "Marca necessaria per il matching senza GTIN");
        }
        if (!leftBrand.equals(rightBrand)) {
            return new MatchResult(MatchType.CONFLICT, "Marche differenti");
        }

        NormalizedQuantity leftQuantity = normalizeQuantity(left.packageQuantity(), left.packageUnit());
        NormalizedQuantity rightQuantity = normalizeQuantity(right.packageQuantity(), right.packageUnit());
        if (leftQuantity == null || rightQuantity == null) {
            return new MatchResult(MatchType.INSUFFICIENT_DATA, "Formato o quantità non normalizzabili");
        }
        if (!leftQuantity.unit().equals(rightQuantity.unit())
                || leftQuantity.amount().compareTo(rightQuantity.amount()) != 0) {
            return new MatchResult(MatchType.CONFLICT, "Formato o quantità differenti");
        }

        return new MatchResult(MatchType.STRONG_ATTRIBUTES,
                "Nome, marca e quantità normalizzata coincidono");
    }

    private static String normalizeGtin(String value) {
        if (!hasText(value)) return null;
        String digits = value.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{8}|\\d{12,14}") || !hasValidCheckDigit(digits)) return null;
        return digits;
    }

    private static boolean hasValidCheckDigit(String digits) {
        int sum = 0;
        int weight = 3;
        for (int index = digits.length() - 2; index >= 0; index--) {
            sum += Character.digit(digits.charAt(index), 10) * weight;
            weight = 4 - weight;
        }
        int expected = (10 - (sum % 10)) % 10;
        return expected == Character.digit(digits.charAt(digits.length() - 1), 10);
    }

    private static String normalizeText(String value) {
        if (!hasText(value)) return null;
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        String normalized = NON_ALPHANUMERIC.matcher(decomposed).replaceAll(" ").trim();
        return normalized.isEmpty() ? null : normalized.replaceAll("\\s+", " ");
    }

    private static NormalizedQuantity normalizeQuantity(BigDecimal amount, String unit) {
        if (amount == null || amount.signum() <= 0 || !hasText(unit)) return null;
        String normalizedUnit = unit.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        UnitFactor factor = UNIT_FACTORS.get(normalizedUnit);
        if (factor == null) return null;
        return new NormalizedQuantity(amount.multiply(factor.factor()).stripTrailingZeros(), factor.canonicalUnit());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record UnitFactor(String canonicalUnit, BigDecimal factor) {}
    private record NormalizedQuantity(BigDecimal amount, String unit) {}

    public record ProductIdentity(String gtin, String name, String brand,
                                  BigDecimal packageQuantity, String packageUnit) {}

    public enum MatchType {
        EXACT_GTIN,
        STRONG_ATTRIBUTES,
        NO_MATCH,
        CONFLICT,
        INSUFFICIENT_DATA,
        INVALID_DATA
    }

    public record MatchResult(MatchType type, String reason) {
        public boolean matched() {
            return type == MatchType.EXACT_GTIN || type == MatchType.STRONG_ATTRIBUTES;
        }
    }
}
