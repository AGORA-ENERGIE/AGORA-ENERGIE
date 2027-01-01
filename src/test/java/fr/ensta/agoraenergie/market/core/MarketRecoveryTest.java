package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.integration.adapters.InMemoryContractValidator;
import fr.ensta.agoraenergie.integration.adapters.InMemoryEnergyAvailabilityProvider;
import fr.ensta.agoraenergie.integration.adapters.InMemoryMarketParticipant;
import fr.ensta.agoraenergie.integration.adapters.SimpleGridCapacityProvider;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.MarketPersistenceException;
import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.market.pricing.AuctionPricing;
import fr.ensta.agoraenergie.market.pricing.PriceQuote;
import fr.ensta.agoraenergie.market.pricing.PricingStrategies;
import fr.ensta.agoraenergie.market.pricing.PricingStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static fr.ensta.agoraenergie.market.core.MarketTestFixture.bd;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Redémarrages, pannes et concurrence : aucun échange ne doit être perdu ni exécuté deux fois. */
public class MarketRecoveryTest {

    @TempDir
    public Path dir;

    private final InMemoryEnergyAvailabilityProvider energy = new InMemoryEnergyAvailabilityProvider();
    private final InMemoryMarketParticipant alice = new InMemoryMarketParticipant("alice", "Alice", bd("100"));
    private final InMemoryMarketParticipant bob = new InMemoryMarketParticipant("bob", "Bob", bd("100"));
    private FailingRepository repository;

    private EnergyMarket market(EnergyAvailabilityProvider energyPort, GridCapacityProvider grid) {
        repository = new FailingRepository(dir);
        EnergyMarket market = new EnergyMarket(repository, energyPort, grid, InMemoryContractValidator.permissive());
        market.registerParticipant(alice);
        market.registerParticipant(bob);
        market.start();
        return market;
    }

    private EnergyMarket market() {
        return market(energy, SimpleGridCapacityProvider.unlimited());
    }

    /** Alice vend 5 kWh, Bob les achète : 5 x 0.15 = 0.75 EUR. */
    private void submitPair(EnergyMarket market) throws Exception {
        energy.setAvailableEnergy("alice", bd("50"));
        market.submitOffer("alice", OfferType.SELL, bd("5"), bd("0.10"));
        market.submitOffer("bob", OfferType.BUY, bd("5"), bd("0.20"));
    }

    private void assertPaidOnce() {
        assertEquals(bd("99.25"), bob.getBalance());
        assertEquals(bd("100.75"), alice.getBalance());
        assertEquals(0, bd("45").compareTo(energy.getAvailableEnergy("alice")));
    }

    private void assertNothingMoved() {
        assertEquals(bd("100.00"), bob.getBalance());
        assertEquals(bd("100.00"), alice.getBalance());
        assertEquals(0, bd("50").compareTo(energy.getAvailableEnergy("alice")));
        assertEquals(0, energy.getPendingReservationCount());
    }

    // ------------------------------------------------------------ redémarrage

    @Test
    public void restoresFullStateAfterRestart() throws Exception {
        MarketTestFixture f = new MarketTestFixture(dir);
        EnergyMarket market = f.start();
        f.participant("alice", "100", "50");
        f.participant("bob", "100", "0");
        Offer sell = market.submitOffer("alice", OfferType.SELL, bd("10"), bd("0.10"));
        Offer buy = market.submitOffer("bob", OfferType.BUY, bd("4"), bd("0.20"));
        Transaction tx = market.runMatching().get(0);
        Offer cancelled = market.submitOffer("alice", OfferType.SELL, bd("1"), bd("0.50"));
        market.cancelOffer(cancelled.getId());
        Offer shortLived = market.submitOffer("alice", OfferType.SELL, bd("1"), bd("0.50"), Duration.ofHours(1));
        List<MarketEvent> before = market.getHistoryService().getFullHistory();
        f.clock.advance(Duration.ofHours(2)); // l'offre expire pendant l'arrêt

        EnergyMarket restarted = f.restart();
        assertEquals(OfferStatus.PARTIALLY_FILLED, restarted.getOffer(sell.getId()).get().getStatus());
        assertEquals(0, bd("6").compareTo(restarted.getOffer(sell.getId()).get().getRemainingQuantity()));
        assertEquals(OfferStatus.FILLED, restarted.getOffer(buy.getId()).get().getStatus());
        assertEquals(OfferStatus.CANCELLED, restarted.getOffer(cancelled.getId()).get().getStatus());
        assertEquals(OfferStatus.EXPIRED, restarted.getOffer(shortLived.getId()).get().getStatus());
        assertEquals(1, restarted.getActiveOffers().size());
        Transaction restored = restarted.getTransaction(tx.getId()).get();
        assertEquals(TransactionStatus.EXECUTED, restored.getStatus());
        assertEquals(tx.getTotalAmount(), restored.getTotalAmount());
        assertEquals(bd("0.1500"), restarted.getStatistics().getLastTradePrice());

        // l'historique antérieur est intact et le reste de l'offre est encore négociable
        List<MarketEvent> after = restarted.getHistoryService().getFullHistory();
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i).getId(), after.get(i).getId());
        }
        Offer next = restarted.submitOffer("bob", OfferType.BUY, bd("6"), bd("0.20"));
        assertTrue(next.getSequence() > shortLived.getSequence());
        assertEquals(1, restarted.runMatching().size());
        assertEquals(OfferStatus.FILLED, restarted.getOffer(sell.getId()).get().getStatus());
    }

    @Test
    public void restoresPricingStrategyAfterRestart() {
        EnergyMarket market = market();
        market.setPricingStrategy(new AuctionPricing(bd("0.25")));
        market.stop();
        assertEquals("AUCTION{k=0.25}", market().getPricingStrategy().describe());
    }

    @Test
    public void reportsCorruptedJournalLinesAndKeepsThem() throws Exception {
        EnergyMarket market = market();
        submitPair(market);
        market.stop();
        Path journal = dir.resolve("market-history.jsonl");
        Files.write(journal, "{\"id\":\"EVT-tronq".getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
        byte[] before = Files.readAllBytes(journal);

        EnergyMarket restarted = market();
        assertEquals(2, restarted.getActiveOffers().size());
        assertEquals(1, restarted.getHistoryService().getEventsByType(MarketEventType.JOURNAL_RECOVERY).size());
        byte[] after = Files.readAllBytes(journal);
        assertArrayEquals(before, java.util.Arrays.copyOf(after, before.length));
    }

    // ------------------------------------------------------- pannes des modules

    @Test
    public void gridNotificationFailureDoesNotUndoNorRepeatTheTrade() throws Exception {
        EnergyMarket market = market(energy, new BrokenRecordingGrid());
        submitPair(market);
        assertEquals(TransactionStatus.EXECUTED, market.runMatching().get(0).getStatus());
        assertTrue(market.runMatching().isEmpty());
        assertPaidOnce();
        MarketEvent error = market.getHistoryService().getEventsByType(MarketEventType.OPERATION_REJECTED).get(0);
        assertEquals("recordTransfer", error.getData().get("operation"));
        assertEquals(market.getTransactions().get(0).getId(), error.getTransactionId().get());
    }

    @Test
    public void refundsBuyerWhenEnergyCannotBeDelivered() throws Exception {
        EnergyMarket market = market(new BrokenConfirmationEnergy(energy), SimpleGridCapacityProvider.unlimited());
        submitPair(market);
        assertThrows(IllegalStateException.class, market::runMatching);
        assertNothingMoved();
        assertEquals(TransactionStatus.CANCELLED, market.getTransactions().get(0).getStatus());
        assertEquals(2, market.getActiveOffers().size());
    }

    @Test
    public void refundsBuyerWhenSellerCannotBeCredited() throws Exception {
        EnergyMarket market = market();
        market.registerParticipant(new fr.ensta.agoraenergie.market.ports.MarketParticipant() {
            @Override
            public String getParticipantId() {
                return "alice";
            }

            @Override
            public BigDecimal getBalance() {
                return BigDecimal.ZERO;
            }

            @Override
            public void debit(BigDecimal amount) {
                throw new AssertionError("jamais débitée");
            }

            @Override
            public void credit(BigDecimal amount) {
                throw new IllegalStateException("compte bloqué");
            }
        });
        submitPair(market);
        assertThrows(IllegalStateException.class, market::runMatching);
        assertNothingMoved();
    }

    @Test
    public void tradesTooSmallToCostOneCentDoNotBlockTheMarket() throws Exception {
        EnergyMarket market = market();
        energy.setAvailableEnergy("alice", bd("1"));
        market.submitOffer("alice", OfferType.SELL, bd("0.001"), bd("0.10"));
        market.submitOffer("bob", OfferType.BUY, bd("0.001"), bd("0.20"));
        Transaction tx = market.runMatching().get(0);
        assertEquals(TransactionStatus.EXECUTED, tx.getStatus());
        assertEquals(bd("0.00"), tx.getTotalAmount());
        assertEquals(bd("100.00"), bob.getBalance());
        assertEquals(0, bd("0.999").compareTo(energy.getAvailableEnergy("alice")));
    }

    // ----------------------------------------------------------- pannes du disque

    @Test
    public void journalFailureBeforePaymentMovesNothing() throws Exception {
        EnergyMarket market = market();
        submitPair(market);
        repository.failFrom(MarketEventType.TRANSACTION_ACCEPTED);
        assertThrows(MarketPersistenceException.class, market::runMatching);
        assertNothingMoved();

        // arrêt brutal : seule PROPOSED est sur le disque, les offres restent négociables
        EnergyMarket restarted = market();
        assertEquals(TransactionStatus.CANCELLED, restarted.getTransactions().get(0).getStatus());
        assertEquals(2, restarted.getActiveOffers().size());
        restarted.runMatching();
        assertPaidOnce();
    }

    @Test
    public void journalFailureAfterPaymentIsCaughtUpWhenTheDiskRecovers() throws Exception {
        EnergyMarket market = market();
        submitPair(market);
        repository.failFrom(MarketEventType.TRANSACTION_EXECUTED);
        assertThrows(MarketPersistenceException.class, market::runMatching);
        assertPaidOnce();
        assertEquals(TransactionStatus.EXECUTED, market.getTransactions().get(0).getStatus());
        // journal toujours en panne : aucune nouvelle opération n'est acceptée
        assertThrows(MarketPersistenceException.class,
                () -> market.submitOffer("bob", OfferType.BUY, bd("1"), bd("0.20")));
        assertTrue(market.getActiveOffers().isEmpty());

        repository.repair();
        assertTrue(market.runMatching().isEmpty());
        market.stop();
        EnergyMarket restarted = market();
        assertEquals(TransactionStatus.EXECUTED, restarted.getTransactions().get(0).getStatus());
        assertEquals(2, restarted.getOffersByStatus(OfferStatus.FILLED).size());
        assertTrue(restarted.runMatching().isEmpty());
        assertPaidOnce();
    }

    @Test
    public void crashDuringSettlementNeverRepeatsTheTrade() throws Exception {
        EnergyMarket market = market();
        submitPair(market);
        repository.failFrom(MarketEventType.TRANSACTION_EXECUTED);
        assertThrows(MarketPersistenceException.class, market::runMatching);

        // processus tué avant le rétablissement du disque : le journal s'arrête à ACCEPTED
        EnergyMarket restarted = market();
        Transaction tx = restarted.getTransactions().get(0);
        assertEquals(TransactionStatus.CANCELLED, tx.getStatus());
        assertTrue(tx.getStatusReason().contains("vérifier les soldes"));
        assertEquals(2, restarted.getOffersByStatus(OfferStatus.CANCELLED).size());
        assertTrue(restarted.runMatching().isEmpty());
        assertPaidOnce();
    }

    @Test
    public void crashBetweenTransactionAndOfferEventsIsRepairedOnce() throws Exception {
        EnergyMarket market = market();
        submitPair(market);
        repository.failFrom(MarketEventType.OFFER_FILLED);
        assertThrows(MarketPersistenceException.class, market::runMatching);

        EnergyMarket restarted = market();
        assertEquals(2, restarted.getOffersByStatus(OfferStatus.FILLED).size());
        assertTrue(restarted.getActiveOffers().isEmpty());
        assertTrue(restarted.runMatching().isEmpty());
        assertPaidOnce();
        restarted.stop();
        assertEquals(2, market().getHistoryService().getEventsByType(MarketEventType.OFFER_FILLED).size());
    }

    // ------------------------------------------------------ stratégie personnalisée

    @Test
    public void customStrategyMustBeRegisteredToSurviveRestart() {
        EnergyMarket market = market();
        PricingStrategy custom = new SellerPriceStrategy("PRIX_VENDEUR_TEST");
        assertThrows(IllegalArgumentException.class, () -> market.setPricingStrategy(custom));
        assertEquals("AUCTION", market.getPricingStrategy().getName());

        PricingStrategies.register("prix_vendeur_test", p -> new SellerPriceStrategy("PRIX_VENDEUR_TEST"));
        market.setPricingStrategy(custom);
        market.stop();
        assertEquals("PRIX_VENDEUR_TEST", market().getPricingStrategy().getName());
    }

    // ------------------------------------------------ double exécution, concurrence

    @Test
    public void transactionCannotBeExecutedTwice() throws Exception {
        MarketTestFixture f = new MarketTestFixture(dir);
        ParticipantRegistry registry = new ParticipantRegistry();
        registry.register(alice);
        registry.register(bob);
        energy.setAvailableEnergy("alice", bd("50"));
        TransactionExecutor executor = new TransactionExecutor(new MarketValidator(f.contracts, energy, f.grid),
                registry, energy, f.grid, new MarketEventPublisher(f.repository), f.clock);
        Offer sell = Offer.create("alice", OfferType.SELL, bd("10"), bd("0.10"), f.clock.instant(),
                f.clock.instant().plusSeconds(60), 1);
        Offer buy = Offer.create("bob", OfferType.BUY, bd("10"), bd("0.20"), f.clock.instant(),
                f.clock.instant().plusSeconds(60), 2);
        Transaction tx = Transaction.propose(buy, sell, bd("5"), bd("0.15"), "AUCTION", "", f.clock.instant());
        Transaction duplicate = tx.copy(); // même identifiant, encore au statut PROPOSED

        assertTrue(executor.execute(tx, buy, sell).isSuccess());
        assertTrue(executor.isProcessed(tx.getId()));
        assertThrows(IllegalStateException.class, () -> executor.execute(tx, buy, sell));
        assertThrows(IllegalStateException.class, () -> executor.execute(duplicate, buy, sell));
        assertPaidOnce();
    }

    @Test
    public void concurrentOperationsKeepAccountsConsistent() throws Exception {
        final EnergyMarket market = market();
        energy.setAvailableEnergy("alice", bd("50"));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            final boolean sell = i % 2 == 0;
            tasks.add(pool.submit(() -> {
                market.submitOffer(sell ? "alice" : "bob", sell ? OfferType.SELL : OfferType.BUY, bd("0.4"),
                        sell ? bd("0.10") : bd("0.20"));
                market.runMatching();
                return null;
            }));
        }
        for (Future<?> task : tasks) {
            task.get();
        }
        pool.shutdown();
        assertEquals(50, market.getTransactions().size());
        assertEquals(bd("97.00"), bob.getBalance());   // 50 x 0.06 EUR
        assertEquals(bd("103.00"), alice.getBalance());
        assertEquals(0, bd("30").compareTo(energy.getAvailableEnergy("alice")));
        assertTrue(market.getActiveOffers().isEmpty());
        assertFalse(market.getHistoryService().getFullHistory().isEmpty());
    }

    // ------------------------------------------------------------------ simulations

    private static final class SellerPriceStrategy implements PricingStrategy {
        private final String name;

        private SellerPriceStrategy(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Optional<PriceQuote> computePrice(Offer buy, Offer sell, MarketContext context) {
            return Optional.of(new PriceQuote(sell.getLimitPrice(), name, "prix du vendeur"));
        }

        @Override
        public Map<String, String> getParameters() {
            return Collections.emptyMap();
        }
    }

    private static final class BrokenRecordingGrid implements GridCapacityProvider {
        @Override
        public BigDecimal getAvailableTransitCapacity(String from, String to) {
            return bd("1000");
        }

        @Override
        public boolean canTransfer(String from, String to, BigDecimal quantity) {
            return true;
        }

        @Override
        public BigDecimal computeLosses(String from, String to, BigDecimal quantity) {
            return BigDecimal.ZERO;
        }

        @Override
        public void recordTransfer(String from, String to, BigDecimal quantity) {
            throw new IllegalStateException("module réseau en panne");
        }
    }

    private static final class BrokenConfirmationEnergy implements EnergyAvailabilityProvider {
        private final EnergyAvailabilityProvider delegate;

        private BrokenConfirmationEnergy(EnergyAvailabilityProvider delegate) {
            this.delegate = delegate;
        }

        @Override
        public BigDecimal getAvailableEnergy(String id) {
            return delegate.getAvailableEnergy(id);
        }

        @Override
        public String reserveEnergy(String id, BigDecimal quantity) throws InsufficientEnergyException {
            return delegate.reserveEnergy(id, quantity);
        }

        @Override
        public void confirmReservation(String reservationId) {
            throw new IllegalStateException("batterie déconnectée");
        }

        @Override
        public void releaseReservation(String reservationId) {
            delegate.releaseReservation(reservationId);
        }
    }
}
