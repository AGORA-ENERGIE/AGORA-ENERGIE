package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEvents;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.Transaction;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reconstruit l'état du marché en rejouant le journal (event sourcing simplifié).
 * <p>
 * Chaque événement d'offre ou de transaction contient un instantané complet de l'objet après
 * l'opération : le rejeu consiste donc à conserver, pour chaque identifiant, le dernier
 * instantané rencontré. Les événements incohérents sont ignorés et signalés dans
 * {@link MarketState#getWarnings()}. Cette classe ne modifie jamais le journal.
 * <p>
 * Une transaction exécutée fait foi : si l'exécution correspondante d'une offre manque (arrêt brutal
 * entre deux écritures), elle est déduite des transactions et signalée dans
 * {@link MarketState#getMissingEvents()}, pour que la quantité ne soit jamais vendue deux fois.
 */
public final class MarketStateReconstructor {

    /**
     * @param events événements dans l'ordre du journal
     * @return l'état reconstruit
     */
    public MarketState rebuild(List<MarketEvent> events) {
        Map<String, Offer> offers = new LinkedHashMap<>();
        Map<String, Transaction> transactions = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        long maxSequence = 0;
        BigDecimal lastTradePrice = null;
        for (MarketEvent event : events) {
            try {
                if (MarketEvents.hasOfferSnapshot(event)) {
                    Offer offer = MarketEvents.offerFromEvent(event);
                    offers.put(offer.getId(), offer);
                    maxSequence = Math.max(maxSequence, offer.getSequence());
                }
                if (MarketEvents.hasTransactionSnapshot(event)) {
                    Transaction tx = MarketEvents.transactionFromEvent(event);
                    transactions.put(tx.getId(), tx);
                    if (tx.isExecuted()) {
                        lastTradePrice = tx.getUnitPrice();
                    }
                }
            } catch (RuntimeException e) {
                warnings.add("Événement #" + event.getSequence() + " (" + event.getType() + ") ignoré : "
                        + e.getMessage());
            }
        }
        List<MarketEvent> missing = applyMissingFills(offers, transactions, warnings);
        return new MarketState(offers, transactions, maxSequence, lastTradePrice, warnings, missing);
    }

    private static List<MarketEvent> applyMissingFills(Map<String, Offer> offers, Map<String, Transaction> transactions,
                                                       List<String> warnings) {
        Map<String, BigDecimal> executed = new LinkedHashMap<>();
        Map<String, Transaction> lastTransaction = new LinkedHashMap<>();
        for (Transaction tx : transactions.values()) {
            if (tx.isExecuted()) {
                for (String offerId : new String[]{tx.getBuyOfferId(), tx.getSellOfferId()}) {
                    executed.merge(offerId, tx.getQuantity(), BigDecimal::add);
                    lastTransaction.put(offerId, tx);
                }
            }
        }
        List<MarketEvent> missing = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : executed.entrySet()) {
            Offer offer = offers.get(e.getKey());
            if (offer == null || e.getValue().compareTo(offer.getFilledQuantity()) <= 0) {
                continue;
            }
            BigDecimal gap = e.getValue().subtract(offer.getFilledQuantity());
            Transaction tx = lastTransaction.get(e.getKey());
            OfferStatus previous = offer.getStatus();
            try {
                offer.fill(gap, tx.getLastUpdatedAt());
                missing.add(MarketEvents.offerFilled(offer, previous, tx.getId(), gap, tx.getLastUpdatedAt()));
            } catch (RuntimeException error) {
                warnings.add("Offre " + offer.getId() + " incohérente avec ses transactions : " + error.getMessage());
            }
        }
        return missing;
    }
}
