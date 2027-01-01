package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.integration.adapters.InMemoryMarketParticipant;
import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.MarketStatisticsDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.ExpiredContractException;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.pricing.AuctionPricing;
import fr.ensta.agoraenergie.market.pricing.DynamicPricing;
import fr.ensta.agoraenergie.market.pricing.FixedPricing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static fr.ensta.agoraenergie.market.core.MarketTestFixture.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les classes et méthodes de test sont publiques : IntelliJ les exécute dans le module Java nommé. */
public class EnergyMarketTest {

    @TempDir
    public Path dir;

    private MarketTestFixture f;
    private EnergyMarket market;
    private InMemoryMarketParticipant alice;
    private InMemoryMarketParticipant bob;
    private InMemoryMarketParticipant carol;

    @BeforeEach
    public void setUp() {
        f = new MarketTestFixture(dir);
        market = f.start();
        alice = f.participant("alice", "100", "50");   // vendeuse
        bob = f.participant("bob", "100", "0");        // acheteur
        carol = f.participant("carol", "100", "50");
    }

    private Offer sell(String who, String qty, String price) throws Exception {
        return market.submitOffer(who, OfferType.SELL, bd(qty), bd(price));
    }

    private Offer buy(String who, String qty, String price) throws Exception {
        return market.submitOffer(who, OfferType.BUY, bd(qty), bd(price));
    }

    private long countEvents(MarketEventType type) {
        return market.getHistoryService().getEventsByType(type).size();
    }

    // ------------------------------------------------------------- offres

    @Test
    public void createsBuyOffer() throws Exception {
        Offer offer = buy("bob", "5", "0.20");
        assertEquals(OfferType.BUY, offer.getType());
        assertEquals(OfferStatus.ACTIVE, offer.getStatus());
        assertEquals(0, bd("5").compareTo(offer.getRemainingQuantity()));
        assertEquals(MarketTestFixture.T0, offer.getCreatedAt());
        assertEquals(MarketTestFixture.T0.plus(MarketConfiguration.DEFAULT_OFFER_VALIDITY), offer.getExpiresAt());
        assertEquals(1, market.getActiveBuyOffers().size());
        assertEquals(1, countEvents(MarketEventType.OFFER_CREATED));
    }

    @Test
    public void createsSellOffer() throws Exception {
        Offer offer = sell("alice", "3.5", "0.12");
        assertTrue(offer.isSell());
        assertEquals(1, market.getActiveSellOffers().size());
        assertEquals(offer.getId(), market.getOffer(offer.getId()).get().getId());
        assertTrue(offer.getId().startsWith("OFF-"));
    }

    @Test
    public void returnedOffersAreDefensiveCopies() throws Exception {
        Offer offer = sell("alice", "5", "0.12");
        offer.cancel(Instant.now());
        assertEquals(OfferStatus.ACTIVE, market.getOffer(offer.getId()).get().getStatus());
    }

    @Test
    public void rejectsInvalidOffers() {
        assertThrows(InvalidOfferException.class, () -> buy("bob", "0", "0.20"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "-2", "0.20"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "1", "0"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "1", "-0.1"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "1.0001", "0.20"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "1", "0.123456"));
        assertThrows(InvalidOfferException.class, () -> buy("bob", "1", "99"));
        assertThrows(InvalidOfferException.class, () -> buy("unknown", "1", "0.20"));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("", OfferType.BUY, bd("1"), bd("0.2")));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", null, bd("1"), bd("0.2")));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", OfferType.BUY, null, bd("0.2")));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", OfferType.BUY, bd("1"), null));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", OfferType.BUY, bd("1"), bd("0.2"),
                MarketTestFixture.T0.minusSeconds(1)));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", OfferType.BUY, bd("1"), bd("0.2"),
                (Duration) null));
        assertThrows(InvalidOfferException.class, () -> market.submitOffer("bob", OfferType.BUY, bd("1"), bd("0.2"),
                Duration.ofHours(-1)));
        assertTrue(market.getActiveOffers().isEmpty());
        List<MarketEvent> rejected = market.getHistoryService().getEventsByType(MarketEventType.OFFER_REJECTED);
        assertEquals(15, rejected.size());
        assertEquals(MarketEvent.Outcome.FAILURE, rejected.get(0).getOutcome());
        assertEquals("InvalidOfferException", rejected.get(0).getData().get("errorType"));
        assertTrue(rejected.get(0).getReason().isPresent());
    }

    @Test
    public void refusesOperationsWhenStopped() {
        market.stop();
        assertFalse(market.isRunning());
        assertThrows(IllegalStateException.class, () -> buy("bob", "1", "0.2"));
        assertThrows(IllegalStateException.class, () -> market.runMatching());
        assertThrows(IllegalStateException.class, () -> market.expireOffers());
        assertThrows(IllegalStateException.class, () -> market.cancelOffer("x"));
        market.stop(); // idempotent
        assertEquals(1, countEvents(MarketEventType.MARKET_STOPPED));
    }

    @Test
    public void startIsIdempotent() {
        market.start();
        assertEquals(1, countEvents(MarketEventType.MARKET_STARTED));
    }

    // ---------------------------------------------------------- matching

    @Test
    public void matchesTwoCompatibleOffersCompletely() throws Exception {
        Offer s = sell("alice", "5", "0.10");
        Offer b = buy("bob", "5", "0.20");
        List<Transaction> txs = market.runMatching();

        assertEquals(1, txs.size());
        Transaction tx = txs.get(0);
        assertEquals(TransactionStatus.EXECUTED, tx.getStatus());
        assertEquals(bd("0.1500"), tx.getUnitPrice());
        assertEquals(bd("0.75"), tx.getTotalAmount());
        assertEquals("alice", tx.getSellerId());
        assertEquals("bob", tx.getBuyerId());
        assertEquals(s.getId(), tx.getSellOfferId());
        assertEquals(b.getId(), tx.getBuyOfferId());
        assertEquals(AuctionPricing.NAME, tx.getPricingStrategy());

        assertEquals(bd("99.25"), bob.getBalance());
        assertEquals(bd("100.75"), alice.getBalance());
        assertEquals(0, bd("45").compareTo(f.energy.getAvailableEnergy("alice")));
        assertEquals(0, f.energy.getPendingReservationCount());

        assertEquals(OfferStatus.FILLED, market.getOffer(s.getId()).get().getStatus());
        assertEquals(OfferStatus.FILLED, market.getOffer(b.getId()).get().getStatus());
        assertTrue(market.getActiveOffers().isEmpty());
        assertEquals(2, market.getOffersByStatus(OfferStatus.FILLED).size());
        assertEquals(2, market.getClosedOffers().size());
    }

    @Test
    public void doesNotMatchIncompatibleOffers() throws Exception {
        sell("alice", "5", "0.25");
        buy("bob", "5", "0.20");
        assertTrue(market.runMatching().isEmpty());
        assertEquals(2, market.getActiveOffers().size());
        assertEquals(bd("100.00"), bob.getBalance());
    }

    @Test
    public void executesPartiallyAndKeepsRemainderInBook() throws Exception {
        Offer s = sell("alice", "10", "0.10");
        Offer b1 = buy("bob", "4", "0.20");
        Transaction first = market.runMatching().get(0);
        assertEquals(0, bd("4").compareTo(first.getQuantity()));

        Offer afterFirst = market.getOffer(s.getId()).get();
        assertEquals(OfferStatus.PARTIALLY_FILLED, afterFirst.getStatus());
        assertEquals(0, bd("6").compareTo(afterFirst.getRemainingQuantity()));
        assertEquals(0, bd("4").compareTo(afterFirst.getFilledQuantity()));
        assertEquals(1, market.getActiveSellOffers().size());
        assertEquals(OfferStatus.FILLED, market.getOffer(b1.getId()).get().getStatus());

        buy("carol", "6", "0.30");
        Transaction second = market.runMatching().get(0);
        assertEquals(s.getId(), second.getSellOfferId());
        assertEquals(OfferStatus.FILLED, market.getOffer(s.getId()).get().getStatus());
        assertEquals(2, market.getTransactionsByParticipant("alice").size());
        assertEquals(1, countEvents(MarketEventType.OFFER_PARTIALLY_FILLED) - 0 /* sell partial */);
    }

    @Test
    public void oneBuyOfferMatchesSeveralSellOffersInPriceTimeOrder() throws Exception {
        Offer expensive = sell("alice", "2", "0.15");
        Offer cheapFirst = sell("carol", "2", "0.10");
        f.clock.advance(Duration.ofSeconds(1));
        Offer cheapSecond = sell("alice", "2", "0.10");
        buy("bob", "5", "0.20");

        List<Transaction> txs = market.runMatching();
        assertEquals(3, txs.size());
        assertEquals(cheapFirst.getId(), txs.get(0).getSellOfferId());
        assertEquals(cheapSecond.getId(), txs.get(1).getSellOfferId());
        assertEquals(expensive.getId(), txs.get(2).getSellOfferId());
        assertEquals(0, bd("1").compareTo(txs.get(2).getQuantity()));
        assertEquals(OfferStatus.PARTIALLY_FILLED, market.getOffer(expensive.getId()).get().getStatus());
    }

    @Test
    public void participantCannotBuyOwnOffer() throws Exception {
        sell("alice", "5", "0.10");
        buy("alice", "5", "0.20");
        assertTrue(market.runMatching().isEmpty());
        assertEquals(2, market.getActiveOffers().size());
    }

    @Test
    public void autoMatchOnSubmit() throws Exception {
        market.updateConfiguration(market.getConfiguration().withAutoMatchOnSubmit(true));
        sell("alice", "5", "0.10");
        Offer b = buy("bob", "5", "0.20");
        assertEquals(OfferStatus.FILLED, b.getStatus());
        assertEquals(1, market.getTransactions().size());
    }

    // ---------------------------------------------------- annulation, expiration

    @Test
    public void cancelsOffer() throws Exception {
        Offer s = sell("alice", "5", "0.10");
        Offer cancelled = market.cancelOffer(s.getId());
        assertEquals(OfferStatus.CANCELLED, cancelled.getStatus());
        assertTrue(market.getActiveOffers().isEmpty());
        assertEquals(1, market.getAllOffers().size());
        assertEquals(1, countEvents(MarketEventType.OFFER_CANCELLED));

        InvalidOfferException again = assertThrows(InvalidOfferException.class, () -> market.cancelOffer(s.getId()));
        assertEquals(s.getId(), again.getOfferId());
        assertThrows(InvalidOfferException.class, () -> market.cancelOffer("OFF-unknown"));
        assertThrows(InvalidOfferException.class, () -> market.cancelOffer(null));
        assertEquals(3, countEvents(MarketEventType.OPERATION_REJECTED));
    }

    @Test
    public void cancelledOfferIsNotMatched() throws Exception {
        Offer s = sell("alice", "5", "0.10");
        market.cancelOffer(s.getId());
        buy("bob", "5", "0.20");
        assertTrue(market.runMatching().isEmpty());
    }

    @Test
    public void expiresOffers() throws Exception {
        Offer s = market.submitOffer("alice", OfferType.SELL, bd("5"), bd("0.10"), Duration.ofHours(1));
        f.clock.advance(Duration.ofHours(2));
        buy("bob", "5", "0.20");
        List<Offer> expired = market.expireOffers();
        assertEquals(1, expired.size());
        assertEquals(OfferStatus.EXPIRED, market.getOffer(s.getId()).get().getStatus());
        assertTrue(market.runMatching().isEmpty());
        assertEquals(1, countEvents(MarketEventType.OFFER_EXPIRED));
        assertTrue(market.expireOffers().isEmpty());
    }

    @Test
    public void matchingExpiresOffersFirst() throws Exception {
        market.submitOffer("alice", OfferType.SELL, bd("5"), bd("0.10"), MarketTestFixture.T0.plusSeconds(60));
        buy("bob", "5", "0.20");
        f.clock.advance(Duration.ofMinutes(5));
        assertTrue(market.runMatching().isEmpty());
        assertEquals(1, market.getOffersByStatus(OfferStatus.EXPIRED).size());
    }

    // ---------------------------------------------------------- stratégies

    @Test
    public void changesPricingStrategy() throws Exception {
        market.setPricingStrategy(new FixedPricing(bd("0.12")));
        assertEquals(FixedPricing.NAME, market.getPricingStrategy().getName());
        assertEquals(FixedPricing.NAME, market.getConfiguration().getPricingStrategyName());
        assertEquals(FixedPricing.NAME, f.repository.loadConfiguration().get().getPricingStrategyName());
        assertEquals(1, countEvents(MarketEventType.PRICING_STRATEGY_CHANGED));

        sell("alice", "2", "0.10");
        buy("bob", "2", "0.20");
        Transaction tx = market.runMatching().get(0);
        assertEquals(bd("0.1200"), tx.getUnitPrice());
        assertEquals(FixedPricing.NAME, tx.getPricingStrategy());

        market.setPricingStrategy(new DynamicPricing(bd("0.15"), bd("1"), bd("0.05"), bd("0.40")));
        sell("alice", "2", "0.10");
        buy("bob", "6", "0.30");
        Transaction dyn = market.runMatching().get(0);
        // D=6, S=2 -> I=0.5 -> p=0.15*1.5=0.225
        assertEquals(bd("0.2250"), dyn.getUnitPrice());
    }

    @Test
    public void fixedPriceOutsideLimitsPreventsMatch() throws Exception {
        market.setPricingStrategy(new FixedPricing(bd("0.50")));
        sell("alice", "2", "0.10");
        buy("bob", "2", "0.20");
        assertTrue(market.runMatching().isEmpty());
    }

    @Test
    public void updateConfigurationChangesStrategyAndIsJournaled() {
        MarketConfiguration cfg = market.getConfiguration().withPricingStrategy("FIXED",
                java.util.Collections.singletonMap("communityPrice", "0.2"));
        market.updateConfiguration(cfg);
        assertEquals("FIXED", market.getPricingStrategy().getName());
        assertEquals(1, countEvents(MarketEventType.CONFIGURATION_CHANGED));
        assertThrows(IllegalArgumentException.class,
                () -> market.updateConfiguration(cfg.withPricingStrategy("UNKNOWN", null)));
    }

    // --------------------------------------------------------------- refus

    @Test
    public void rejectsBuyOfferWithInsufficientBalance() {
        InsufficientBalanceException e = assertThrows(InsufficientBalanceException.class,
                () -> buy("bob", "1000", "0.50"));
        assertEquals("bob", e.getParticipantId());
        assertEquals(bd("500.00"), e.getRequiredAmount());
        assertEquals(bd("100.00"), e.getAvailableBalance());
    }

    @Test
    public void cancelsTransactionWhenBalanceBecomesInsufficient() throws Exception {
        sell("alice", "10", "0.10");
        Offer b = buy("bob", "10", "0.20");
        bob.debit(bd("99.5")); // le solde baisse après la soumission
        List<Transaction> txs = market.runMatching();
        assertEquals(1, txs.size());
        assertEquals(TransactionStatus.CANCELLED, txs.get(0).getStatus());
        assertTrue(txs.get(0).getStatusReason().contains("Solde insuffisant"));
        assertEquals(OfferStatus.ACTIVE, market.getOffer(b.getId()).get().getStatus());
        assertEquals(0, bd("50").compareTo(f.energy.getAvailableEnergy("alice")));
        assertEquals(bd("0.50"), bob.getBalance());
        MarketEvent cancelled = market.getHistoryService().getEventsByType(MarketEventType.TRANSACTION_CANCELLED).get(0);
        assertEquals("InsufficientBalanceException", cancelled.getData().get("errorType"));
        // la paire est exclue : un second cycle retente puis échoue à nouveau, sans boucle infinie
        assertEquals(1, market.runMatching().size());
    }

    @Test
    public void rejectsOfferWithExpiredContract() {
        f.contracts.setContract("bob", MarketTestFixture.T0.minusSeconds(1));
        ExpiredContractException e = assertThrows(ExpiredContractException.class, () -> buy("bob", "1", "0.2"));
        assertEquals("bob", e.getParticipantId());
    }

    @Test
    public void cancelsTransactionWhenContractExpiresBeforeExecution() throws Exception {
        f.contracts.setContract("alice", MarketTestFixture.T0.plusSeconds(30));
        sell("alice", "5", "0.10");
        buy("bob", "5", "0.20");
        f.clock.advance(Duration.ofMinutes(1));
        Transaction tx = market.runMatching().get(0);
        assertEquals(TransactionStatus.CANCELLED, tx.getStatus());
        assertEquals(bd("100.00"), bob.getBalance());
    }

    @Test
    public void rejectsTransactionWhenGridCapacityIsInsufficient() throws Exception {
        f.grid.setMaxTransferCapacity(bd("2"));
        sell("alice", "5", "0.10");
        buy("bob", "5", "0.20");
        Transaction tx = market.runMatching().get(0);
        assertEquals(TransactionStatus.REJECTED_NETWORK, tx.getStatus());
        assertTrue(tx.getStatusReason().contains("Capacité réseau insuffisante"));
        assertEquals(bd("100.00"), bob.getBalance());
        assertEquals(bd("100.00"), alice.getBalance());
        assertEquals(0, bd("50").compareTo(f.energy.getAvailableEnergy("alice")));
        assertEquals(0, f.energy.getPendingReservationCount());
        assertEquals(1, countEvents(MarketEventType.TRANSACTION_ACCEPTED));
        assertEquals(1, countEvents(MarketEventType.TRANSACTION_REJECTED_NETWORK));
    }

    @Test
    public void rejectsTransactionWhenGridLinkIsBlocked() throws Exception {
        f.grid.blockLink("alice", "bob");
        sell("alice", "5", "0.10");
        buy("bob", "5", "0.20");
        assertEquals(TransactionStatus.REJECTED_NETWORK, market.runMatching().get(0).getStatus());
    }

    @Test
    public void rejectsSellOfferWithoutEnergyAndCancelsWhenEnergyDisappears() throws Exception {
        assertThrows(InsufficientEnergyException.class, () -> sell("bob", "1", "0.10"));
        sell("alice", "5", "0.10");
        buy("bob", "5", "0.20");
        f.energy.setAvailableEnergy("alice", bd("1"));
        Transaction tx = market.runMatching().get(0);
        assertEquals(TransactionStatus.CANCELLED, tx.getStatus());
        assertTrue(tx.getStatusReason().contains("Energie insuffisante"));
    }

    @Test
    public void resourceChecksCanBeDisabledAtSubmission() throws Exception {
        market.updateConfiguration(market.getConfiguration().withCheckResourcesOnSubmission(false));
        Offer s = sell("bob", "1", "0.10"); // bob n'a pas d'énergie
        assertNotNull(s);
    }

    @Test
    public void recordsGridLosses() throws Exception {
        f.grid.setLossRate(bd("0.02"));
        sell("alice", "10", "0.10");
        buy("bob", "10", "0.20");
        assertEquals(bd("0.200"), market.runMatching().get(0).getEnergyLosses());
    }

    // ------------------------------------------------- listeners & stats

    @Test
    public void notifiesListenersAndSurvivesFaultyListener() throws Exception {
        final List<String> calls = new ArrayList<>();
        market.addListener(new MarketEventListener() {
            @Override
            public void onMarketEvent(MarketHistoryDTO event) {
                throw new IllegalStateException("listener défaillant");
            }
        });
        MarketEventListener listener = new MarketEventListener() {
            @Override
            public void onOfferCreated(OfferDTO offer) {
                calls.add("created");
            }

            @Override
            public void onOfferStatusChanged(OfferDTO offer, OfferStatus previousStatus) {
                calls.add("status:" + offer.getStatus());
            }

            @Override
            public void onOfferCancelled(OfferDTO offer) {
                calls.add("cancelled");
            }

            @Override
            public void onTransactionExecuted(TransactionDTO transaction) {
                calls.add("executed");
            }

            @Override
            public void onTransactionRejected(TransactionDTO transaction, String reason) {
                calls.add("rejected");
            }

            @Override
            public void onPricingStrategyChanged(String previousStrategy, String newStrategy) {
                calls.add("strategy");
            }
        };
        market.addListener(listener);
        sell("alice", "5", "0.10");
        buy("bob", "5", "0.20");
        market.runMatching();
        Offer c = sell("alice", "1", "0.30");
        market.cancelOffer(c.getId());
        market.setPricingStrategy(new FixedPricing(bd("0.2")));
        f.grid.setMaxTransferCapacity(BigDecimal.ZERO);
        sell("alice", "1", "0.10");
        buy("bob", "1", "0.30");
        market.runMatching();

        assertTrue(calls.contains("created"));
        assertTrue(calls.contains("executed"));
        assertTrue(calls.contains("status:FILLED"));
        assertTrue(calls.contains("cancelled"));
        assertTrue(calls.contains("status:CANCELLED"));
        assertTrue(calls.contains("strategy"));
        assertTrue(calls.contains("rejected"));
        assertTrue(market.removeListener(listener));
    }

    @Test
    public void computesStatistics() throws Exception {
        sell("alice", "10", "0.10");
        buy("bob", "4", "0.20");
        buy("carol", "2", "0.05");
        market.runMatching();
        MarketStatisticsDTO stats = market.getStatistics();
        assertTrue(stats.isRunning());
        assertEquals(1, stats.getActiveSellOffers());
        assertEquals(1, stats.getActiveBuyOffers());
        assertEquals(1, stats.getPartiallyFilledOffers());
        assertEquals(1, stats.getExecutedTransactions());
        assertEquals(0, bd("4").compareTo(stats.getTradedEnergy()));
        assertEquals(bd("0.60"), stats.getTradedValue());
        assertEquals(bd("0.1500"), stats.getAveragePrice());
        assertEquals(bd("0.1500"), stats.getLastTradePrice());
        assertEquals(bd("0.05"), stats.getBestBid().stripTrailingZeros());
        assertEquals(0, bd("0.05").compareTo(stats.getSpread()));
        assertEquals(3, stats.getTotalOffers());
        assertEquals(1, stats.getFilledOffers());
        assertTrue(stats.getHistoryEventCount() > 5);
        assertNotNull(stats.toString());
        assertEquals(0, bd("6").compareTo(market.getMarketContext().getTotalSupply()));
    }

    @Test
    public void transactionQueriesByPeriod() throws Exception {
        sell("alice", "1", "0.10");
        buy("bob", "1", "0.20");
        market.runMatching();
        f.clock.advance(Duration.ofHours(1));
        sell("alice", "1", "0.10");
        buy("carol", "1", "0.20");
        market.runMatching();
        Instant t1 = MarketTestFixture.T0.plus(Duration.ofMinutes(30));
        assertEquals(1, market.getTransactionsBetween(null, t1).size());
        assertEquals(1, market.getTransactionsBetween(t1, null).size());
        assertEquals(2, market.getTransactions().size());
        String id = market.getTransactions().get(0).getId();
        assertEquals(id, market.getTransaction(id).get().getId());
        assertFalse(market.getTransaction("nope").isPresent());
        assertFalse(market.getTransaction(null).isPresent());
        assertFalse(market.getOffer(null).isPresent());
    }

    @Test
    public void participantRegistryOperations() {
        assertTrue(market.findParticipant("alice").isPresent());
        assertEquals(3, market.getParticipants().size());
        assertTrue(market.unregisterParticipant("carol"));
        assertFalse(market.unregisterParticipant("carol"));
        assertFalse(market.unregisterParticipant(null));
        assertThrows(IllegalArgumentException.class,
                () -> market.registerParticipant(new InMemoryMarketParticipant(" ", "x", BigDecimal.ONE)));
        assertNotNull(market.getEnergyProvider());
        assertEquals(3, market.getOffersByParticipant("alice").size() + 3);
    }
}
