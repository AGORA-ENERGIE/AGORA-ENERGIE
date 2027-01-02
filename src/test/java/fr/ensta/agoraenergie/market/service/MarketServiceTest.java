package fr.ensta.agoraenergie.market.service;

import fr.ensta.agoraenergie.integration.adapters.InMemoryContractValidator;
import fr.ensta.agoraenergie.integration.adapters.InMemoryEnergyAvailabilityProvider;
import fr.ensta.agoraenergie.integration.adapters.InMemoryMarketParticipant;
import fr.ensta.agoraenergie.integration.adapters.SimpleGridCapacityProvider;
import fr.ensta.agoraenergie.market.demo.MarketDemo;
import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.TransactionStatus;
import fr.ensta.agoraenergie.market.persistence.JsonMarketRepository;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.pricing.FixedPricing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La façade suffit à elle seule pour piloter le marché, comme le fera l'interface JavaFX. */
public class MarketServiceTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @TempDir
    public Path dir;

    private MarketService service;

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private MarketService.Builder builder() {
        InMemoryEnergyAvailabilityProvider energy = new InMemoryEnergyAvailabilityProvider();
        energy.setAvailableEnergy("alice", bd("50"));
        return MarketService.builder().dataDirectory(dir).energyProvider(energy)
                .gridProvider(SimpleGridCapacityProvider.unlimited())
                .contractValidator(InMemoryContractValidator.permissive())
                .clock(Clock.fixed(T0, ZoneOffset.UTC));
    }

    @BeforeEach
    public void setUp() {
        service = builder().build();
        service.registerParticipant(new InMemoryMarketParticipant("alice", "Alice", bd("100")));
        service.registerParticipant(new InMemoryMarketParticipant("bob", "Bob", bd("100")));
        service.start();
    }

    @Test
    public void managesOffers() throws Exception {
        OfferDTO sell = service.createSellOffer("alice", bd("5"), bd("0.10"));
        OfferDTO buy = service.createBuyOffer("bob", bd("2"), bd("0.05"));
        OfferDTO timed = service.createOffer("bob", OfferType.BUY, bd("1"), bd("0.04"), Duration.ofHours(2));
        assertEquals(T0.plus(Duration.ofHours(2)), timed.getExpiresAt());
        assertEquals(3, service.getActiveOffers().size());
        assertEquals(sell.getId(), service.getSellOffers().get(0).getId());
        assertEquals(buy.getId(), service.getBuyOffers().get(0).getId());
        assertEquals(2, service.getOffersByParticipant("bob").size());
        assertTrue(sell.isActive());

        OfferDTO cancelled = service.cancelOffer(buy.getId());
        assertEquals(OfferStatus.CANCELLED, cancelled.getStatus());
        assertFalse(cancelled.isActive());
        assertEquals(1, service.getClosedOffers().size());
        assertEquals(3, service.getAllOffers().size());
        assertTrue(service.expireOffers().isEmpty());
        assertEquals(OfferStatus.CANCELLED, service.getOffer(buy.getId()).get().getStatus());
        assertFalse(service.getOffer("inconnue").isPresent());
        assertThrows(UnsupportedOperationException.class, () -> service.getAllOffers().clear());
    }

    @Test
    public void exposesTradesThroughImmutableDtos() throws Exception {
        OfferDTO sell = service.createSellOffer("alice", bd("8"), bd("0.10"));
        service.createBuyOffer("bob", bd("2"), bd("0.20"));
        TransactionDTO tx = service.runMatching().get(0);
        assertTrue(tx.isExecuted());
        assertEquals(TransactionStatus.EXECUTED, tx.getStatus());
        assertEquals("alice", tx.getSellerId());
        assertEquals("bob", tx.getBuyerId());
        assertEquals(sell.getId(), tx.getSellOfferId());
        assertNotNull(tx.getBuyOfferId());
        assertEquals(bd("2.000"), tx.getQuantity());
        assertEquals(bd("0.1500"), tx.getUnitPrice());
        assertEquals(bd("0.30"), tx.getTotalAmount());
        assertEquals(0, tx.getEnergyLosses().signum());
        assertEquals("AUCTION", tx.getPricingStrategy());
        assertFalse(tx.getPricingDetails().isEmpty());
        assertNull(tx.getStatusReason());
        assertEquals(T0, tx.getCreatedAt());
        assertEquals(T0, tx.getLastUpdatedAt());
        assertTrue(tx.toString().contains("EXECUTED"));

        OfferDTO filled = service.getOffer(sell.getId()).get();
        assertEquals(0, bd("25").compareTo(filled.getFillRatePercent()));
        assertEquals(bd("2.000"), filled.getFilledQuantity());
        assertEquals(bd("6.000"), filled.getRemainingQuantity());
        assertEquals(bd("8.000"), filled.getInitialQuantity());
        assertEquals(OfferType.SELL, filled.getType());
        assertEquals("alice", filled.getParticipantId());
        assertEquals(bd("0.1000"), filled.getLimitPrice());
        assertEquals(1, filled.getSequence());
        assertEquals(T0, filled.getCreatedAt());
        assertEquals(T0, filled.getLastUpdatedAt());

        assertEquals(1, service.getTransactions().size());
        assertEquals(tx.getId(), service.getTransaction(tx.getId()).get().getId());
        assertFalse(service.getTransaction("inconnue").isPresent());
        assertEquals(1, service.getTransactionsByParticipant("bob").size());
        assertEquals(1, service.getTransactionsBetween(T0, null).size());
        assertEquals(1, service.getStatistics().getExecutedTransactions());
    }

    @Test
    public void exposesHistory() throws Exception {
        OfferDTO sell = service.createSellOffer("alice", bd("1"), bd("0.10"));
        service.createBuyOffer("bob", bd("1"), bd("0.20"));
        TransactionDTO tx = service.runMatching().get(0);
        assertEquals(3, service.getOfferHistory(sell.getId()).size());
        assertTrue(service.getTransactionHistory(tx.getId()).size() >= 3);
        assertFalse(service.getParticipantHistory("bob").isEmpty());
        assertEquals(service.getFullHistory().size(), service.getHistoryBetween(T0, null).size());
        MarketHistoryDTO event = service.getHistoryByType(MarketEventType.OFFER_FILLED).get(1);
        assertEquals(sell.getId(), event.getOfferId());
        assertEquals(tx.getId(), event.getTransactionId());
        assertEquals("alice", event.getParticipantId());
        assertEquals(MarketEventType.OFFER_FILLED, event.getType());
        assertEquals(MarketEventType.Category.OFFER, event.getCategory());
        assertEquals(T0, event.getTimestamp());
        assertNotNull(event.getId());
        assertNotNull(event.getOutcome());
        assertNull(event.getReason());
        assertTrue(event.getSequence() > 1);
        assertEquals("1.000", event.getData().get("filledQuantity"));
        assertFalse(event.getSummary().isEmpty());
        assertFalse(event.toString().isEmpty());
    }

    @Test
    public void managesMarketAndListeners() throws Exception {
        final List<MarketEventType> received = new ArrayList<>();
        MarketEventListener listener = new MarketEventListener() {
            @Override
            public void onMarketEvent(MarketHistoryDTO event) {
                received.add(event.getType());
            }
        };
        service.addListener(listener);
        service.setPricingStrategy(new FixedPricing(bd("0.12")));
        assertEquals("FIXED", service.getPricingStrategyName());
        assertTrue(service.getPricingStrategyDescription().contains("0.12"));
        service.updateConfiguration(service.getConfiguration().withMaxOfferPrice(bd("1")));
        assertTrue(received.contains(MarketEventType.PRICING_STRATEGY_CHANGED));
        assertTrue(received.contains(MarketEventType.CONFIGURATION_CHANGED));
        assertTrue(service.removeListener(listener));
        assertTrue(service.unregisterParticipant("bob"));
        assertNotNull(service.getEnergyMarket());
        assertTrue(service.isRunning());
        service.stop();
        assertFalse(service.isRunning());
        assertThrows(IllegalStateException.class, service::runMatching);
    }

    @Test
    public void surfacesBusinessErrorsWithDetails() {
        InvalidOfferException invalid = assertThrows(InvalidOfferException.class,
                () -> service.createBuyOffer("bob", bd("-1"), bd("0.20")));
        assertEquals("InvalidOfferException", invalid.getErrorCode());
        assertThrows(InsufficientBalanceException.class, () -> service.createBuyOffer("bob", bd("1000"), bd("0.20")));
        InsufficientEnergyException energy = assertThrows(InsufficientEnergyException.class,
                () -> service.createSellOffer("alice", bd("60"), bd("0.20")));
        assertEquals("alice", energy.getParticipantId());
        assertEquals(bd("60"), energy.getRequestedQuantity());
        assertEquals(bd("50"), energy.getAvailableQuantity());
    }

    @Test
    public void builderRequiresPortsAndSupportsCustomRepository() {
        assertThrows(NullPointerException.class, () -> MarketService.builder().build());
        MarketService other = builder().repository(new JsonMarketRepository(dir.resolve("autre"), false)).build();
        other.start();
        assertTrue(other.getAllOffers().isEmpty());
        assertTrue(other.getFullHistory().size() == 1);
    }

    @Test
    public void defaultDirectoryIsConfigurable() {
        String previous = System.getProperty(MarketService.DATA_DIR_PROPERTY);
        try {
            System.clearProperty(MarketService.DATA_DIR_PROPERTY);
            assertEquals(Paths.get("data", "market"), MarketService.defaultDataDirectory());
            System.setProperty(MarketService.DATA_DIR_PROPERTY, "ailleurs");
            assertEquals(Paths.get("ailleurs"), MarketService.defaultDataDirectory());
        } finally {
            if (previous == null) {
                System.clearProperty(MarketService.DATA_DIR_PROPERTY);
            } else {
                System.setProperty(MarketService.DATA_DIR_PROPERTY, previous);
            }
        }
    }

    @Test
    public void demoRunsTwiceOnTheSameDirectory() throws Exception {
        String demoDir = dir.resolve("demo").toString();
        MarketDemo.main(new String[]{demoDir});
        int first = new JsonMarketRepository(Paths.get(demoDir)).readJournal().getEvents().size();
        MarketDemo.main(new String[]{demoDir});
        assertTrue(new JsonMarketRepository(Paths.get(demoDir)).readJournal().getEvents().size() > first);
    }
}
