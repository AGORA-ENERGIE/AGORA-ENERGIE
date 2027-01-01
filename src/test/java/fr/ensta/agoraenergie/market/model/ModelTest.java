package fr.ensta.agoraenergie.market.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Invariants et transitions des objets du modèle. */
public class ModelTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant END = T0.plusSeconds(60);

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static Offer offer(String quantity, String price) {
        return Offer.create("alice", OfferType.SELL, bd(quantity), bd(price), T0, END, 1);
    }

    private static Offer restored(String remaining, OfferStatus status) {
        return Offer.restore("OFF-1", "alice", OfferType.SELL, bd("5"), bd(remaining), bd("0.1"), T0, END, 1, status, null);
    }

    private static Transaction transaction() {
        Offer buy = Offer.create("bob", OfferType.BUY, bd("5"), bd("0.2"), T0, END, 2);
        return Transaction.propose(buy, offer("5", "0.1"), bd("5"), bd("0.15"), null, null, T0);
    }

    @Test
    public void offerLifecycle() {
        Offer offer = offer("5", "0.1");
        offer.fill(bd("2"), T0);
        assertEquals(OfferStatus.PARTIALLY_FILLED, offer.getStatus());
        assertThrows(IllegalArgumentException.class, () -> offer.fill(bd("4"), T0));
        assertThrows(IllegalArgumentException.class, () -> offer.fill(bd("0"), T0));
        offer.fill(bd("3"), T0);
        assertEquals(OfferStatus.FILLED, offer.getStatus());
        assertTrue(offer.getStatus().isTerminal());
        assertThrows(IllegalStateException.class, () -> offer.fill(bd("1"), T0));
        assertThrows(IllegalStateException.class, () -> offer.cancel(T0));
        assertThrows(IllegalStateException.class, () -> offer.expire(T0));
        assertFalse(offer.isTradableAt(T0));
        assertTrue(offer.isExpiredAt(END));
        assertEquals(offer, offer.copy());
        assertEquals(offer.hashCode(), offer.copy().hashCode());
        assertNotEquals(offer, offer("5", "0.1"));
        assertNotEquals(offer, "x");
        assertTrue(offer.toString().contains("FILLED"));
        assertEquals(OfferType.BUY, OfferType.SELL.opposite());
        assertEquals(OfferType.SELL, OfferType.BUY.opposite());
    }

    @Test
    public void offerInvariants() {
        assertThrows(IllegalArgumentException.class, () -> offer("0", "0.1"));
        assertThrows(IllegalArgumentException.class, () -> offer("1", "0"));
        assertThrows(IllegalArgumentException.class, () -> offer("1.0001", "0.1"));
        assertThrows(IllegalArgumentException.class,
                () -> Offer.create(" ", OfferType.SELL, bd("1"), bd("1"), T0, END, 1));
        assertThrows(IllegalArgumentException.class,
                () -> Offer.create("alice", OfferType.SELL, bd("1"), bd("1"), T0, T0, 1));
        assertThrows(IllegalArgumentException.class, () -> restored("6", OfferStatus.ACTIVE));
        assertThrows(IllegalArgumentException.class, () -> restored("1", OfferStatus.FILLED));
        assertThrows(IllegalArgumentException.class, () -> restored("0", OfferStatus.ACTIVE));
        assertEquals(T0, restored("5", OfferStatus.ACTIVE).getLastUpdatedAt());
    }

    @Test
    public void transactionAllowsOnlyDocumentedTransitions() {
        Transaction tx = transaction();
        assertEquals("UNKNOWN", tx.getPricingStrategy());
        assertThrows(IllegalStateException.class, () -> tx.execute(T0, null));
        tx.accept(T0);
        tx.execute(T0, bd("0.1"));
        assertEquals(bd("0.1"), tx.getEnergyLosses());
        assertThrows(IllegalStateException.class, () -> tx.execute(T0, null));
        assertThrows(IllegalStateException.class, () -> tx.cancel(T0, "trop tard"));

        Transaction rejected = transaction();
        rejected.rejectByNetwork(T0, "congestion");
        assertEquals("congestion", rejected.getStatusReason());
        assertTrue(rejected.toString().contains("congestion"));
        assertTrue(rejected.involves("alice") && rejected.involves("bob") && !rejected.involves("carol"));
        assertEquals(rejected, rejected.copy());
        assertEquals(rejected.hashCode(), rejected.copy().hashCode());
        assertNotEquals(rejected, tx);
        assertNotEquals(rejected, null);
        assertFalse(TransactionStatus.PROPOSED.canTransitionTo(null));
        assertFalse(TransactionStatus.PROPOSED.canTransitionTo(TransactionStatus.EXECUTED));
        assertEquals(bd("0.38"), Transaction.computeAmount(bd("2.5"), bd("0.15"))); // 0.375 arrondi au centime
    }

    @Test
    public void configurationIsValidatedAndImmutable() {
        MarketConfiguration c = MarketConfiguration.defaults();
        MarketConfiguration changed = c.withDefaultOfferValidity(Duration.ofHours(1)).withCheckResourcesOnSubmission(false);
        assertEquals(Duration.ofHours(24), c.getDefaultOfferValidity());
        assertEquals(Duration.ofHours(1), changed.getDefaultOfferValidity());
        assertNotEquals(c, changed);
        assertNotEquals(c, "x");
        assertEquals(c, c.withMaxOfferPrice(bd("5")));
        assertEquals(c.hashCode(), c.withMaxOfferPrice(bd("5")).hashCode());
        assertTrue(c.toString().contains("AUCTION"));
        assertThrows(IllegalArgumentException.class, () -> c.withPricingStrategy(" ", null));
        assertThrows(IllegalArgumentException.class, () -> c.withDefaultOfferValidity(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> c.withMaxOfferPrice(BigDecimal.ZERO));
        assertThrows(UnsupportedOperationException.class, () -> c.getPricingParameters().put("k", "1"));
    }

    @Test
    public void snapshotsRoundTripThroughEvents() {
        Offer offer = offer("5", "0.1");
        Offer decoded = MarketEvents.offerFromEvent(MarketEvents.offerCreated(offer, T0));
        assertEquals(offer.toString(), decoded.toString());
        Transaction tx = transaction();
        tx.cancel(T0, "motif");
        Transaction decodedTx = MarketEvents.transactionFromEvent(
                MarketEvents.transactionEvent(MarketEventType.TRANSACTION_CANCELLED, tx, T0, "X"));
        assertEquals(tx.toString(), decodedTx.toString());
        MarketEvent empty = MarketEvent.builder(MarketEventType.OFFER_CREATED, T0).offerId("OFF-1").transactionId("TX-1")
                .putAll(Collections.<String, String>emptyMap()).build();
        assertFalse(MarketEvents.hasOfferSnapshot(empty));
        assertFalse(MarketEvents.hasTransactionSnapshot(empty));
        assertThrows(IllegalArgumentException.class, () -> MarketEvents.offerFromEvent(empty));
        assertThrows(IllegalArgumentException.class, () -> MarketEvents.transactionFromEvent(empty));
        assertFalse(empty.toString().isEmpty());
    }
}
