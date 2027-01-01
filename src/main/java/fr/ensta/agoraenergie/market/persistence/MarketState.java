package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.Transaction;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * État du marché reconstruit par relecture du journal : toutes les offres (y compris
 * historiques) et toutes les transactions, dans leur ordre d'apparition.
 */
public final class MarketState {

    private final Map<String, Offer> offers;
    private final Map<String, Transaction> transactions;
    private final long maxOfferSequence;
    private final BigDecimal lastTradePrice;
    private final List<String> warnings;
    private final List<MarketEvent> missingEvents;

    /**
     * @param offers           offres par identifiant (ordre d'apparition)
     * @param transactions     transactions par identifiant (ordre d'apparition)
     * @param maxOfferSequence plus grand numéro d'ordre d'offre rencontré
     * @param lastTradePrice   prix de la dernière transaction exécutée, ou {@code null}
     * @param warnings         anomalies rencontrées pendant le rejeu
     * @param missingEvents    événements à ajouter au journal pour le compléter
     */
    public MarketState(Map<String, Offer> offers, Map<String, Transaction> transactions, long maxOfferSequence,
                       BigDecimal lastTradePrice, List<String> warnings, List<MarketEvent> missingEvents) {
        this.offers = Collections.unmodifiableMap(new LinkedHashMap<>(offers));
        this.transactions = Collections.unmodifiableMap(new LinkedHashMap<>(transactions));
        this.maxOfferSequence = maxOfferSequence;
        this.lastTradePrice = lastTradePrice;
        this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
        this.missingEvents = Collections.unmodifiableList(new ArrayList<>(missingEvents));
    }

    /** @return les offres par identifiant (non modifiable ; les offres elles-mêmes sont des instances neuves) */
    public Map<String, Offer> getOffers() {
        return offers;
    }

    /** @return les transactions par identifiant (non modifiable) */
    public Map<String, Transaction> getTransactions() {
        return transactions;
    }

    /** @return le plus grand numéro d'ordre d'offre */
    public long getMaxOfferSequence() {
        return maxOfferSequence;
    }

    /** @return le dernier prix d'échange, ou {@code null} */
    public BigDecimal getLastTradePrice() {
        return lastTradePrice;
    }

    /** @return les anomalies rencontrées pendant le rejeu */
    public List<String> getWarnings() {
        return warnings;
    }

    /**
     * @return les exécutions d'offres absentes du journal (arrêt brutal entre l'écriture de la transaction
     * et celle de ses offres). Elles sont déjà appliquées aux offres de cet état.
     */
    public List<MarketEvent> getMissingEvents() {
        return missingEvents;
    }
}
