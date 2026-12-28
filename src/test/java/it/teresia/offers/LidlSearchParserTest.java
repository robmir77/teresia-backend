package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LidlSearchParserTest {
    private final LidlSearchParser parser = new LidlSearchParser(new ObjectMapper());

    @Test
    void parsesNestedGridboxPriceAndEan() {
        String json = """
                {"numFound":1,"offset":0,"items":[{"gridbox":{
                  "meta":{"ean":"8001234567890"},
                  "data":{"productId":"100123","canonicalPath":"/p/latte/p100123",
                    "keyfacts":{"title":"Latte fresco 1 L"},
                    "price":{"price":1.29,"oldPrice":1.59,
                      "basePrice":{"text":"1.29 €/l"},"packaging":{"text":"1 l"}}}
                }}]}
                """;
        var parsed = parser.parse(json, "https://www.lidl.it/q/api/search?q=latte", 48);
        assertEquals(1, parsed.totalResults());
        assertTrue(parsed.complete());
        assertEquals(1, parsed.listings().size());
        var item = parsed.listings().get(0);
        assertEquals("100123", item.productId());
        assertEquals("Latte fresco 1 L", item.title());
        assertEquals("8001234567890", item.ean());
        assertEquals("1.29", item.price().toPlainString());
        assertEquals("1.59", item.oldPrice().toPlainString());
        assertEquals("1.29 €/l", item.basePriceText());
        assertEquals("https://www.lidl.it/p/latte/p100123", item.productUrl());
    }

    @Test
    void marksPagedResultsIncompleteAndDoesNotInventMissingFields() {
        String json = """
                {"numFound":95,"offset":0,"items":[{"gridbox":{
                  "meta":{},"data":{"erpNumber":"x-1","title":"Latte UHT",
                    "price":{"price":0.99}}
                }}]}
                """;
        var parsed = parser.parse(json, "url", 48);
        assertFalse(parsed.complete());
        assertNull(parsed.listings().get(0).ean());
        assertNull(parsed.listings().get(0).oldPrice());
        assertNull(parsed.listings().get(0).basePriceText());
    }

    @Test
    void supportsExplicitEmptyResults() {
        var parsed = parser.parse("{\"resultType\":\"empty\",\"numFound\":0}", "url", 48);
        assertTrue(parsed.complete());
        assertTrue(parsed.listings().isEmpty());
    }

    @Test
    void rejectsMalformedPayloadsAndUnsafeProductLinks() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{", "url", 48));
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{\"items\":{}}", "url", 48));
        String json = """
                {"numFound":1,"items":[{"gridbox":{"meta":{},"data":{
                  "productId":"1","title":"Latte","canonicalPath":"//evil.test/x",
                  "price":{"price":1.00}
                }}}]}
                """;
        assertNull(parser.parse(json, "url", 48).listings().get(0).productUrl());
    }
}
