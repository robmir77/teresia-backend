package it.teresia.api;

import it.teresia.offers.OfferSourceAdapter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OfferPriceViewTest {

    @Test
    void exposesPackagePriceAndNormalizedPriceFromNetQuantity() {
        var offer = new OfferSourceAdapter.Offer(
                "offer-1", "retailer-a", "store-1", "Pasta", null, null,
                new BigDecimal("2.00"), "EUR", null, null, new BigDecimal("500"), "g",
                null, null, false, null, null);

        var view = OfferPriceView.from(offer);

        assertEquals(0, new BigDecimal("2.00").compareTo(view.amount()));
        assertEquals("EUR", view.currency());
        assertEquals(0, new BigDecimal("4.00").compareTo(view.unitAmount()));
        assertEquals("€/kg", view.unit());
    }

    @Test
    void normalizesAnExplicitSourceDenominatorBeforeRestProjection() {
        var offer = new OfferSourceAdapter.Offer(
                "offer-2", "retailer-a", "store-1", "Milk", null, null,
                new BigDecimal("1.49"), "EUR", new BigDecimal("0.149"), "100ml",
                null, null, null, null, false, null, null);

        var view = OfferPriceView.from(offer);

        assertEquals(0, new BigDecimal("1.49").compareTo(view.unitAmount()));
        assertEquals("€/l", view.unit());
    }

    @Test
    void doesNotInventUnitPriceWhenQuantityAndQuotedDenominatorAreMissing() {
        var offer = new OfferSourceAdapter.Offer(
                "offer-3", "retailer-a", "store-1", "Product", null, null,
                new BigDecimal("3.00"), "EUR", null, null, null, null,
                null, null, false, null, null);

        var view = OfferPriceView.from(offer);

        assertEquals(0, new BigDecimal("3.00").compareTo(view.amount()));
        assertNull(view.unitAmount());
        assertNull(view.unit());
    }
}
