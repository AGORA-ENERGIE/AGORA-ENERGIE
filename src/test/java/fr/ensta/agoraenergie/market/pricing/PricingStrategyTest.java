package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PricingStrategyTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static Offer offer(OfferType type, String price) {
        return Offer.create(type == OfferType.BUY ? "bob" : "alice", type, bd("1"), bd(price), T0, T0.plusSeconds(60), 1);
    }

    private static MarketContext context(String demand, String supply) {
        return new MarketContext(T0, bd(demand), bd(supply), null, null, 1, 1, null);
    }

    private static BigDecimal price(PricingStrategy strategy, String buy, String sell, String demand, String supply) {
        return strategy.computePrice(offer(OfferType.BUY, buy), offer(OfferType.SELL, sell), context(demand, supply))
                .map(PriceQuote::getPrice).orElse(null);
    }

    @Test
    public void fixedPriceMustRespectBothLimits() {
        FixedPricing fixed = new FixedPricing(bd("0.15"));
        assertEquals(bd("0.1500"), price(fixed, "0.20", "0.10", "1", "1"));
        assertEquals(bd("0.1500"), price(fixed, "0.15", "0.15", "1", "1"));
        assertEquals(null, price(fixed, "0.14", "0.10", "1", "1"));
        assertEquals(null, price(fixed, "0.20", "0.16", "1", "1"));
        assertEquals(bd("0.1500"), fixed.getCommunityPrice());
        assertThrows(IllegalArgumentException.class, () -> new FixedPricing(null));
        assertThrows(IllegalArgumentException.class, () -> new FixedPricing(BigDecimal.ZERO));
    }

    @Test
    public void auctionSharesTheSurplus() {
        assertEquals(bd("0.1500"), price(new AuctionPricing(), "0.20", "0.10", "1", "1"));
        assertEquals(bd("0.1000"), price(new AuctionPricing(bd("0")), "0.20", "0.10", "1", "1"));
        assertEquals(bd("0.2000"), price(new AuctionPricing(bd("1")), "0.20", "0.10", "1", "1"));
        assertEquals(null, price(new AuctionPricing(), "0.10", "0.20", "1", "1"));
        assertEquals(bd("0.5"), new AuctionPricing().getK());
        assertThrows(IllegalArgumentException.class, () -> new AuctionPricing(null));
        assertThrows(IllegalArgumentException.class, () -> new AuctionPricing(bd("-0.1")));
        assertThrows(IllegalArgumentException.class, () -> new AuctionPricing(bd("1.1")));
    }

    @Test
    public void dynamicPriceFollowsSupplyAndDemand() {
        DynamicPricing dynamic = new DynamicPricing(bd("0.20"), bd("0.5"), bd("0.12"), bd("0.28"));
        assertEquals(bd("0.2000"), price(dynamic, "0.50", "0.05", "5", "5"));   // équilibre
        assertEquals(bd("0.2500"), price(dynamic, "0.50", "0.05", "6", "2"));   // I = 0.5
        assertEquals(bd("0.1500"), price(dynamic, "0.50", "0.05", "2", "6"));   // I = -0.5
        assertEquals(bd("0.2800"), price(dynamic, "0.50", "0.05", "10", "0"));  // plafond
        assertEquals(bd("0.1200"), price(dynamic, "0.50", "0.05", "0", "10"));  // plancher
        assertEquals(bd("0.2200"), price(dynamic, "0.22", "0.05", "6", "2"));   // limite de l'acheteur
        assertEquals(bd("0.2000"), price(dynamic, "0.50", "0.05", "0", "0"));   // carnet vide
        assertEquals(null, price(dynamic, "0.50", "0.30", "5", "5"));           // vendeur au-dessus du plafond
        assertEquals(bd("0.2000"), dynamic.getReferencePrice());
        assertEquals(bd("0.5"), dynamic.getSensitivity());
        assertEquals(bd("0.1200"), dynamic.getMinPrice());
        assertEquals(bd("0.2800"), dynamic.getMaxPrice());
    }

    @Test
    public void dynamicRejectsInconsistentParameters() {
        assertThrows(IllegalArgumentException.class, () -> new DynamicPricing(null, bd("1"), bd("1"), bd("1")));
        assertThrows(IllegalArgumentException.class, () -> new DynamicPricing(bd("1"), bd("-1"), bd("1"), bd("1")));
        assertThrows(IllegalArgumentException.class, () -> new DynamicPricing(bd("1"), bd("1"), bd("2"), bd("3")));
        assertThrows(IllegalArgumentException.class, () -> new DynamicPricing(bd("2"), bd("1"), bd("1"), bd("1")));
    }

    @Test
    public void everyStrategyIsRestoredFromItsParameters() {
        PricingStrategy[] strategies = {PricingStrategies.defaultStrategy(), new FixedPricing(bd("0.17")),
                new DynamicPricing(bd("0.20"), bd("0.5"), bd("0.12"), bd("0.28"))};
        for (PricingStrategy strategy : strategies) {
            assertEquals(strategy.describe(), PricingStrategies
                    .create(strategy.getName().toLowerCase(), strategy.getParameters()).describe());
        }
        assertEquals("AUCTION{k=0.5}", PricingStrategies.create("AUCTION", null).describe());
    }

    @Test
    public void factoryRejectsInvalidRequests() {
        Map<String, String> invalid = new HashMap<>();
        invalid.put("communityPrice", "abc");
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.create(null, null));
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.create("INCONNUE", null));
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.create("FIXED", Collections.emptyMap()));
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.create("FIXED", invalid));
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.register(" ", p -> new AuctionPricing()));
        assertThrows(IllegalArgumentException.class, () -> PricingStrategies.register("fixed", p -> new AuctionPricing()));
        assertThrows(NullPointerException.class, () -> PricingStrategies.register("X", null));
    }

    @Test
    public void quoteIsReadable() {
        PriceQuote quote = new PriceQuote(bd("0.15"), "AUCTION", "détail");
        assertEquals("détail", quote.getDetails());
        assertFalse(quote.toString().isEmpty());
        assertTrue(PricingStrategy.isWithinLimits(bd("0.15"), offer(OfferType.BUY, "0.2"), offer(OfferType.SELL, "0.1")));
    }
}
