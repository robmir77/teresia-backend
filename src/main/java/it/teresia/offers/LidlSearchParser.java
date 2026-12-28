package it.teresia.offers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Defensive parser for Lidl's official storefront search JSON response. */
public final class LidlSearchParser {
    private final ObjectMapper mapper;

    public LidlSearchParser(ObjectMapper mapper) { this.mapper = mapper; }

    public ParsedCatalog parse(String json, String sourceUrl, int limit) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Empty Lidl payload");
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Limit must be between 1 and 100");
        try {
            JsonNode root = mapper.readTree(json);
            if (!root.isObject()) throw new IllegalArgumentException("Lidl response must be a JSON object");
            String resultType = root.path("resultType").asText("");
            JsonNode items = root.path("items");
            if (!items.isArray()) {
                if ("empty".equalsIgnoreCase(resultType) || "redirect".equalsIgnoreCase(resultType)) {
                    return new ParsedCatalog(root.path("numFound").asInt(0),
                            root.path("offset").asInt(0), List.of(), true);
                }
                throw new IllegalArgumentException("Lidl response has no items array");
            }

            int total = root.path("numFound").asInt(-1);
            int offset = root.path("offset").asInt(0);
            List<Listing> listings = new ArrayList<>();
            for (JsonNode item : items) {
                if (listings.size() >= limit) break;
                JsonNode gridbox = item.path("gridbox");
                JsonNode data = gridbox.path("data");
                if (!data.isObject()) continue;

                String productId = firstText(data, "productId", "erpNumber");
                String title = firstText(data.path("keyfacts"), "title", "fullTitle");
                if (title == null) title = firstText(data, "title", "fullTitle");
                if (productId == null || title == null || title.isBlank()) continue;

                JsonNode price = data.path("price");
                BigDecimal currentPrice = decimal(price.get("price"));
                if (currentPrice == null || currentPrice.signum() <= 0) continue;
                BigDecimal oldPrice = decimal(price.get("oldPrice"));
                String basePriceText = text(price.path("basePrice"), "text");
                String packagingText = text(price.path("packaging"), "text");
                String ean = text(gridbox.path("meta"), "ean");
                if (ean != null && !ean.matches("[0-9]{8}|[0-9]{12,14}")) ean = null;
                String path = text(data, "canonicalPath");
                String productUrl = safeProductUrl(path);
                listings.add(new Listing(productId, title, ean, currentPrice, oldPrice,
                        basePriceText, packagingText, productUrl));
            }
            boolean complete = total >= 0 && offset + items.size() >= total;
            return new ParsedCatalog(total, offset, List.copyOf(listings), complete);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid Lidl search JSON", exception);
        }
    }

    private static String safeProductUrl(String path) {
        if (path == null || path.isBlank()) return null;
        if (path.startsWith("https://www.lidl.it/")) return path;
        if (path.startsWith("/") && !path.startsWith("//")) return "https://www.lidl.it" + path;
        return null;
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (node.isNumber()) return node.decimalValue();
        String value = node.asText().trim().replace(',', '.');
        if (value.isEmpty()) return null;
        try { return new BigDecimal(value); } catch (NumberFormatException ignored) { return null; }
    }

    public record Listing(String productId, String title, String ean, BigDecimal price,
                          BigDecimal oldPrice, String basePriceText, String packagingText,
                          String productUrl) {}
    public record ParsedCatalog(int totalResults, int offset, List<Listing> listings, boolean complete) {}
}
