package it.teresia.offers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Defensive parser for ALDI Italia's product-search-suggestion JSON response. */
public final class AldiProductSearchParser {
    private static final Pattern SELLING_SIZE = Pattern.compile("^\\s*([0-9]+(?:[.,][0-9]+)?)\\s*(kg|g|mg|l|cl|ml|pz|pezzi?)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPARISON_UNIT = Pattern.compile("/\\s*([0-9]+(?:[.,][0-9]+)?)\\s*(kg|g|mg|l|cl|ml|pz|pezzi?)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DISPLAY_PRICE = Pattern.compile("^\\s*([0-9]+(?:[.,][0-9]{1,2})?)");

    private final ObjectMapper mapper;

    public AldiProductSearchParser(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public ParsedCatalog parse(String json, String sourceUrl, int limit) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Empty ALDI payload");
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Limit must be between 1 and 100");
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode products = root.path("data").path("products");
            if (!products.isArray()) throw new IllegalArgumentException("ALDI response has no data.products array");

            List<Listing> listings = new ArrayList<>();
            for (JsonNode product : products) {
                if (listings.size() >= limit) break;
                String sku = text(product, "sku");
                String name = text(product, "name");
                if (sku == null || sku.isBlank() || name == null || name.isBlank()) continue;

                JsonNode price = product.path("price");
                BigDecimal amount = cents(price.hasNonNull("amountRelevant")
                        ? price.get("amountRelevant") : price.get("amount"));
                if (amount == null || amount.signum() <= 0) continue;

                BigDecimal comparison = cents(price.get("comparison"));
                String comparisonUnit = comparisonUnit(text(price, "comparisonDisplay"));
                Size sellingSize = parseSize(text(product, "sellingSize"));
                BigDecimal previousPrice = displayPrice(text(price, "wasPriceDisplay"));
                String currency = text(price, "currencyCode");
                if (currency == null || !currency.matches("[A-Z]{3}")) currency = "EUR";

                listings.add(new Listing(
                        sku, name, text(product, "brandName"), amount, currency,
                        comparison, comparisonUnit,
                        sellingSize == null ? null : sellingSize.quantity(),
                        sellingSize == null ? null : sellingSize.unit(),
                        previousPrice,
                        bool(product, "notForSale", false),
                        product.has("notForSale") && !product.get("notForSale").isNull(),
                        bool(product, "discontinued", false),
                        bool(product, "isAbstract", false),
                        text(product, "notForSaleReason"),
                        text(product, "onSaleDate"),
                        sourceUrl));
            }
            // This endpoint is a suggestion/search response, not a complete catalogue feed.
            return new ParsedCatalog(List.copyOf(listings), false);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid ALDI product search JSON", exception);
        }
    }

    private static BigDecimal cents(JsonNode value) {
        if (value == null || value.isNull() || !value.isNumber()) return null;
        return value.decimalValue().movePointLeft(2);
    }

    private static BigDecimal displayPrice(String value) {
        if (value == null) return null;
        Matcher matcher = DISPLAY_PRICE.matcher(value.replace("\u00a0", " ").trim());
        if (!matcher.find()) return null;
        try { return new BigDecimal(matcher.group(1).replace(',', '.')); }
        catch (NumberFormatException ignored) { return null; }
    }

    private static String comparisonUnit(String value) {
        if (value == null) return null;
        Matcher matcher = COMPARISON_UNIT.matcher(value.trim());
        if (!matcher.find()) return null;
        return matcher.group(1).replace(',', '.') + " " + matcher.group(2).toLowerCase(Locale.ROOT);
    }

    private static Size parseSize(String value) {
        if (value == null) return null;
        Matcher matcher = SELLING_SIZE.matcher(value);
        if (!matcher.matches()) return null;
        try {
            BigDecimal quantity = new BigDecimal(matcher.group(1).replace(',', '.'));
            if (quantity.signum() <= 0) return null;
            return new Size(quantity, matcher.group(2).toLowerCase(Locale.ROOT));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean bool(JsonNode node, String field, boolean defaultValue) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? defaultValue : value.asBoolean(defaultValue);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private record Size(BigDecimal quantity, String unit) {}

    public record Listing(String sku, String name, String brand, BigDecimal amount,
                          String currency, BigDecimal unitAmount, String unit,
                          BigDecimal packageQuantity, String packageUnit,
                          BigDecimal previousPrice, boolean notForSale, boolean notForSaleKnown,
                          boolean discontinued, boolean abstractProduct,
                          String notForSaleReason, String onSaleDate, String sourceUrl) {
        /** notForSale is an online-channel restriction; it does not prove physical-store unavailability. */
        public boolean eligibleForPhysicalPriceDisplay() {
            return !discontinued && !abstractProduct;
        }

        public boolean onlinePurchasable() {
            return notForSaleKnown && !notForSale && !discontinued && !abstractProduct;
        }
    }

    public record ParsedCatalog(List<Listing> listings, boolean complete) {}
}
