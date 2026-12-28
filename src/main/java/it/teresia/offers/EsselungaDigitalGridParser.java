package it.teresia.offers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Defensive parser for Esselunga Digital Grid product/promotion JSON. */
public final class EsselungaDigitalGridParser {
    private final ObjectMapper mapper;
    private final Clock clock;

    public EsselungaDigitalGridParser(ObjectMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    public ParsedCatalog parse(String json, String sourceUrl, int limit) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Empty Esselunga payload");
        if (limit < 1) throw new IllegalArgumentException("Limit must be positive");
        try {
            JsonNode root = mapper.readTree(json);
            if (!"OK".equalsIgnoreCase(root.path("status").asText())
                    || root.path("error_code").asInt(200) != 200) {
                throw new IllegalArgumentException("Esselunga catalog response is not successful");
            }
            JsonNode items = root.path("items");
            if (!items.isArray()) throw new IllegalArgumentException("Esselunga items array is missing");

            int itemFound = Math.max(items.size(), root.path("item_found").asInt(items.size()));
            List<OfferSourceAdapter.Offer> offers = new ArrayList<>();
            Instant now = clock.instant();
            for (JsonNode item : items) {
                if (offers.size() >= limit) break;
                String itemId = text(item, "id");
                String code = text(item, "code");
                String title = text(item, "title");
                BigDecimal basePrice = decimal(item, "prezzo");
                if (title == null || title.isBlank() || basePrice == null || basePrice.signum() <= 0) continue;

                Promotion promotion = activePromotion(item, now);
                BigDecimal amount = promotion == null ? basePrice : promotion.price();
                String conditions = promotion == null ? null : promotion.description();
                String offerId = itemId != null ? itemId : code;
                if (offerId == null || offerId.isBlank()) continue;

                offers.add(new OfferSourceAdapter.Offer(
                        offerId, "esselunga", null, title, null, null,
                        amount, "EUR", null, null, null, null,
                        promotion == null ? null : promotion.validFrom(),
                        promotion == null ? null : promotion.validUntil(),
                        false, conditions, sourceUrl));
            }
            boolean complete = itemFound <= items.size() && offers.size() < limit;
            return new ParsedCatalog(itemFound, items.size(), List.copyOf(offers), complete);
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid Esselunga Digital Grid JSON", exception);
        }
    }

    private static Promotion activePromotion(JsonNode item, Instant now) {
        JsonNode prices = item.path("promozioni_prezzoPromo");
        JsonNode starts = item.path("promozioni_dataInizioPromoArticolo");
        JsonNode ends = item.path("promozioni_dataFinePromoArticolo");
        JsonNode descriptions = item.path("promozioni_desMeccanica");
        JsonNode percentages = item.path("promozioni_scontoPercentuale");
        if (!prices.isArray() || !starts.isArray() || !ends.isArray()) return null;

        int size = Math.min(prices.size(), Math.min(starts.size(), ends.size()));
        for (int i = 0; i < size; i++) {
            BigDecimal price = decimal(prices.get(i));
            Instant from = instant(starts.get(i));
            Instant until = instant(ends.get(i));
            if (price == null || price.signum() <= 0 || from == null || until == null
                    || !until.isAfter(from) || now.isBefore(from) || !now.isBefore(until)) continue;
            String description = textAt(descriptions, i);
            String percentage = textAt(percentages, i);
            StringBuilder condition = new StringBuilder("Promozione Esselunga");
            if (description != null && !description.isBlank()) condition.append(": ").append(description);
            if (percentage != null && !percentage.isBlank()) condition.append(" (").append(percentage).append("%)");
            return new Promotion(price, from, until, condition.toString());
        }
        return null;
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return decimal(node == null ? null : node.get(field));
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (node.isNumber()) return node.decimalValue();
        String value = node.asText().trim();
        if (value.isEmpty()) return null;
        try { return new BigDecimal(value); } catch (NumberFormatException ignored) { return null; }
    }

    private static Instant instant(JsonNode node) {
        if (node == null || node.isNull() || node.asText().isBlank()) return null;
        try { return OffsetDateTime.parse(node.asText()).toInstant(); }
        catch (DateTimeParseException ignored) { return null; }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String textAt(JsonNode array, int index) {
        if (array == null || !array.isArray() || index >= array.size()) return null;
        JsonNode value = array.get(index);
        return value == null || value.isNull() ? null : value.asText();
    }

    public record ParsedCatalog(int itemFound, int returnedItems,
                                List<OfferSourceAdapter.Offer> offers, boolean complete) {}
    private record Promotion(BigDecimal price, Instant validFrom, Instant validUntil, String description) {}
}
