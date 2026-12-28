package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class EsselungaDigitalGridParserTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);
    private final EsselungaDigitalGridParser parser = new EsselungaDigitalGridParser(new ObjectMapper(), CLOCK);

    @Test
    void parsesActivePromotionAndKeepsSourceCodeOutOfGtin() {
        String json = """
                {"status":"OK","error_code":200,"item_found":1,"items":[{
                  "id":"1_149__9960__2150","code":"751013","title":"Esselunga Bio arance Navelina biologiche 1 kg",
                  "prezzo":3.23,"promozioni_prezzoPromo":[2.58],
                  "promozioni_dataInizioPromoArticolo":["2026-12-17T00:00:00Z"],
                  "promozioni_dataFinePromoArticolo":["2026-12-31T00:00:00Z"],
                  "promozioni_desMeccanica":["Sconto %"],"promozioni_scontoPercentuale":["20"]
                }]}
                """;
        var parsed = parser.parse(json, "https://www.esselunga.it/example.json", 10);
        assertEquals(1, parsed.offers().size());
        var offer = parsed.offers().get(0);
        assertEquals("1_149__9960__2150", offer.sourceOfferId());
        assertEquals("esselunga", offer.retailerKey());
        assertNull(offer.ean());
        assertNull(offer.storeId());
        assertEquals("2.58", offer.amount().toPlainString());
        assertEquals(Instant.parse("2026-12-17T00:00:00Z"), offer.validFrom());
        assertEquals(Instant.parse("2026-12-31T00:00:00Z"), offer.validUntil());
        assertTrue(offer.conditions().contains("20%"));
        assertTrue(parsed.complete());
    }

    @Test
    void usesBasePriceWhenPromotionIsExpiredOrMalformed() {
        String json = """
                {"status":"OK","error_code":200,"item_found":1,"items":[{
                  "id":"item-1","title":"Latte intero","prezzo":1.79,
                  "promozioni_prezzoPromo":[0.99],
                  "promozioni_dataInizioPromoArticolo":["2026-12-01T00:00:00Z"],
                  "promozioni_dataFinePromoArticolo":["2026-12-20T00:00:00Z"]
                }]}
                """;
        var offer = parser.parse(json, "https://www.esselunga.it/example.json", 10).offers().get(0);
        assertEquals("1.79", offer.amount().toPlainString());
        assertNull(offer.validUntil());
        assertNull(offer.conditions());
    }

    @Test
    void marksTruncatedCatalogAsPartialAndHonorsLimit() {
        String json = """
                {"status":"OK","error_code":200,"item_found":16,"items":[
                  {"id":"a","title":"Latte A","prezzo":1.0},
                  {"id":"b","title":"Latte B","prezzo":1.2}
                ]}
                """;
        var parsed = parser.parse(json, "https://www.esselunga.it/example.json", 1);
        assertEquals(16, parsed.itemFound());
        assertEquals(2, parsed.returnedItems());
        assertEquals(1, parsed.offers().size());
        assertFalse(parsed.complete());
    }

    @Test
    void skipsItemsWithoutValidPositivePriceAndRejectsBadPayloads() {
        String json = """
                {"status":"OK","error_code":200,"item_found":2,"items":[
                  {"id":"a","title":"Price missing"},
                  {"id":"b","title":"Zero price","prezzo":0}
                ]}
                """;
        assertTrue(parser.parse(json, "https://www.esselunga.it/example.json", 10).offers().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> parser.parse("{", "url", 10));
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"status\":\"ERROR\",\"items\":[]}", "url", 10));
    }
}
