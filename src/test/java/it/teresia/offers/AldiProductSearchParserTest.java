package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AldiProductSearchParserTest {
    private final AldiProductSearchParser parser = new AldiProductSearchParser(new ObjectMapper());

    @Test
    void parsesCentsBrandSkuAndExplicitUnitPriceWithoutTreatingSkuAsGtin() {
        String json = """
                {"data":{"products":[
                  {"sku":"000000000000531446","name":"Panna UHT da cucina senza lattosio",
                   "brandName":"ENJOY FREE!","notForSale":false,"discontinued":false,
                   "sellingSize":"200 ml","contentUnit":"l",
                   "price":{"amount":75,"amountRelevant":75,"comparison":375,
                     "comparisonDisplay":"3,75 € /1 l","wasPriceDisplay":"0,79 €",
                     "currencyCode":"EUR"}}
                ]}}
                """;
        var parsed = parser.parse(json, "https://asl.api.aldi.it/commerce/v3/product-search-suggestion", 20);
        assertFalse(parsed.complete());
        assertEquals(1, parsed.listings().size());
        var item = parsed.listings().get(0);
        assertEquals("000000000000531446", item.sku());
        assertEquals("ENJOY FREE!", item.brand());
        assertEquals("0.75", item.amount().toPlainString());
        assertEquals("3.75", item.unitAmount().toPlainString());
        assertEquals("1 l", item.unit());
        assertEquals("200", item.packageQuantity().toPlainString());
        assertEquals("ml", item.packageUnit());
        assertEquals("0.79", item.previousPrice().toPlainString());
        assertEquals("000000000000531446", item.sku(), "The retailer SKU is retained only as a source identifier");
        assertTrue(item.eligibleForPhysicalPriceDisplay());
        assertTrue(item.onlinePurchasable());
    }

    @Test
    void notForSaleDoesNotExcludePhysicalStorePriceAndMissingFlagIsNotProofOfAvailability() {
        String json = """
                {"data":{"products":[
                  {"sku":"298260","name":"Latte intero UHT","notForSale":true,
                   "price":{"amount":85,"currencyCode":"EUR"}},
                  {"sku":"304029","name":"Latte UHT","price":{"amount":79,"currencyCode":"EUR"}}
                ]}}
                """;
        var items = parser.parse(json, "url", 20).listings();
        assertEquals(2, items.size());
        assertTrue(items.get(0).eligibleForPhysicalPriceDisplay(), "notForSale is online-only");
        assertTrue(items.get(1).eligibleForPhysicalPriceDisplay(), "missing online flag does not block physical price");
        assertFalse(items.get(1).notForSaleKnown(), "missing flag must remain unknown, not be inferred");
    }

    @Test
    void ignoresInvalidPricesAndMalformedProducts() {
        String json = """
                {"data":{"products":[
                  {"sku":"x","name":"Latte senza prezzo","price":{"amount":0}},
                  {"sku":"y","name":"Latte con prezzo non numerico","price":{"amount":"0,85"}}
                ]}}
                """;
        assertTrue(parser.parse(json, "url", 20).listings().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{", "url", 20));
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{\"data\":{}}", "url", 20));
    }

    @Test
    void neverMarksSuggestionEndpointAsCompleteCatalogue() {
        var parsed = parser.parse("{\"data\":{\"products\":[]}}", "url", 20);
        assertFalse(parsed.complete());
    }
}
