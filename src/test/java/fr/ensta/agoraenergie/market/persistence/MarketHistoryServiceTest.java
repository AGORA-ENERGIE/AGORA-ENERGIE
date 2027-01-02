package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.core.EnergyMarket;
import fr.ensta.agoraenergie.market.core.MarketTestFixture;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.MarketEvents;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.Transaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static fr.ensta.agoraenergie.market.core.MarketTestFixture.T0;
import static fr.ensta.agoraenergie.market.core.MarketTestFixture.bd;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MarketHistoryServiceTest {

    @TempDir
    public Path dir;

    private static List<MarketEventType> types(List<MarketEvent> events) {
        List<MarketEventType> result = new ArrayList<>();
        for (MarketEvent event : events) {
            result.add(event.getType());
        }
        return result;
    }

    @Test
    public void consultsWholeHistoryWithoutStartingNorModifying() throws Exception {
        MarketTestFixture f = new MarketTestFixture(dir);
        EnergyMarket market = f.start();
        f.participant("alice", "100", "50");
        f.participant("bob", "100", "0");
        Offer sell = market.submitOffer("alice", OfferType.SELL, bd("10"), bd("0.10"));
        market.submitOffer("bob", OfferType.BUY, bd("4"), bd("0.20"));
        Transaction tx = market.runMatching().get(0);
        f.clock.advance(Duration.ofHours(1));
        market.cancelOffer(sell.getId());
        market.stop();
        byte[] before = Files.readAllBytes(dir.resolve("market-history.jsonl"));

        MarketHistoryService history = new MarketHistoryService(new JsonMarketRepository(dir));
        // création, exécution partielle puis annulation : toutes les étapes restent visibles
        assertEquals(Arrays.asList(MarketEventType.OFFER_CREATED, MarketEventType.OFFER_MATCHED,
                MarketEventType.OFFER_PARTIALLY_FILLED, MarketEventType.OFFER_CANCELLED),
                types(history.getOfferHistory(sell.getId())));
        assertTrue(types(history.getTransactionHistory(tx.getId())).containsAll(Arrays.asList(
                MarketEventType.TRANSACTION_PROPOSED, MarketEventType.TRANSACTION_ACCEPTED,
                MarketEventType.TRANSACTION_EXECUTED)));
        assertTrue(history.getOfferHistory(null).isEmpty());
        assertTrue(history.getTransactionHistory(null).isEmpty());
        assertTrue(history.getEventsByType().isEmpty());
        assertEquals(2, history.getEventsByType(MarketEventType.OFFER_CREATED).size());
        assertEquals(3, history.getEventsByCategory(MarketEventType.Category.TRANSACTION).size());
        assertTrue(history.getEventsByOutcome(MarketEvent.Outcome.FAILURE).isEmpty());
        assertTrue(history.getParticipantHistory("bob").size() >= 4);
        Instant later = T0.plusSeconds(60);
        assertEquals(history.getFullHistory().size(),
                history.getEventsBetween(null, later).size() + history.getEventsBetween(later, null).size());
        assertEquals(2, history.getAllOffers().size());
        assertEquals(2, history.getClosedOffers().size());
        assertEquals(1, history.getAllTransactions().size());
        assertEquals(1, history.getTransactionsBetween(T0, later).size());
        assertTrue(history.getTransactionsBetween(later, null).isEmpty());
        assertTrue(history.getInvalidLines().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> history.getFullHistory().clear());
        assertArrayEquals(before, Files.readAllBytes(dir.resolve("market-history.jsonl")));
    }

    @Test
    public void rebuildIgnoresInconsistentEventsWithWarning() {
        Offer offer = Offer.create("alice", OfferType.SELL, bd("2"), bd("0.10"), T0, T0.plusSeconds(60), 7);
        Offer buy = Offer.create("bob", OfferType.BUY, bd("9"), bd("0.20"), T0, T0.plusSeconds(60), 8);
        MarketEvent created = MarketEvents.offerCreated(offer, T0);
        MarketEvent broken = created.toBuilder().put(MarketEvents.REMAINING_QUANTITY, "99").build();
        // transaction de 9 kWh sur une offre de 2 kWh : incohérence signalée, offre inchangée
        Transaction tx = Transaction.propose(buy, offer, bd("9"), bd("0.15"), "AUCTION", "", T0);
        tx.accept(T0);
        tx.execute(T0, null);
        MarketState state = new MarketStateReconstructor().rebuild(Arrays.asList(created, broken,
                MarketEvents.transactionEvent(MarketEventType.TRANSACTION_EXECUTED, tx, T0, null)));
        assertEquals(2, state.getWarnings().size());
        assertEquals(OfferStatus.ACTIVE, state.getOffers().get(offer.getId()).getStatus());
        assertEquals(7, state.getMaxOfferSequence());
        assertTrue(state.getMissingEvents().isEmpty());
    }
}
