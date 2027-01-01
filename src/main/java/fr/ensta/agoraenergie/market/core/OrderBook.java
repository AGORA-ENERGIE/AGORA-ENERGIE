package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Carnet d'ordres : ensemble des offres <em>ouvertes</em> (ACTIVE ou PARTIALLY_FILLED).
 *
 * <h2>Priorités</h2>
 * <ul>
 *     <li>Ventes : prix croissant (le vendeur le moins cher est servi en premier) ;</li>
 *     <li>Achats : prix décroissant (l'acheteur le plus offrant est servi en premier) ;</li>
 *     <li>À prix égal : priorité chronologique (date de création puis numéro d'arrivée, FIFO).</li>
 * </ul>
 * Les clés de tri (prix, date, numéro) sont immuables : une exécution partielle ne modifie
 * donc pas la position d'une offre, qui reste dans le carnet avec sa quantité restante.
 * <p>
 * Retirer une offre du carnet ne la supprime pas de l'historique : le marché conserve toutes
 * les offres et le journal conserve tous les événements.
 * <p>
 * Cette classe n'est pas thread-safe : elle est protégée par le verrou d'{@link EnergyMarket}.
 */
public final class OrderBook {

    /** Priorité des ventes : prix croissant, puis FIFO. */
    public static final Comparator<Offer> SELL_PRIORITY = Comparator.comparing(Offer::getLimitPrice)
            .thenComparing(Offer::getCreatedAt)
            .thenComparingLong(Offer::getSequence)
            .thenComparing(Offer::getId);

    /** Priorité des achats : prix décroissant, puis FIFO. */
    public static final Comparator<Offer> BUY_PRIORITY = Comparator
            .comparing(Offer::getLimitPrice, Comparator.<BigDecimal>reverseOrder())
            .thenComparing(Offer::getCreatedAt)
            .thenComparingLong(Offer::getSequence)
            .thenComparing(Offer::getId);

    private final Map<String, Offer> offersById = new HashMap<>();
    private final TreeSet<Offer> buyOffers = new TreeSet<>(BUY_PRIORITY);
    private final TreeSet<Offer> sellOffers = new TreeSet<>(SELL_PRIORITY);

    /**
     * Ajoute une offre ouverte au carnet.
     *
     * @param offer offre ouverte
     * @throws IllegalArgumentException si l'offre est clôturée ou déjà présente
     */
    public void add(Offer offer) {
        if (!offer.isOpen()) {
            throw new IllegalArgumentException("Seules les offres ouvertes peuvent entrer dans le carnet : " + offer);
        }
        if (offersById.containsKey(offer.getId())) {
            throw new IllegalArgumentException("Offre déjà présente dans le carnet : " + offer.getId());
        }
        offersById.put(offer.getId(), offer);
        sideOf(offer).add(offer);
    }

    /**
     * Retire une offre du carnet (annulation, expiration, exécution complète).
     *
     * @param offerId identifiant
     * @return l'offre retirée, ou vide si elle n'était pas dans le carnet
     */
    public Optional<Offer> remove(String offerId) {
        Offer offer = offersById.remove(offerId);
        if (offer != null) {
            sideOf(offer).remove(offer);
        }
        return Optional.ofNullable(offer);
    }

    /**
     * Retire du carnet toutes les offres qui ne sont plus ouvertes.
     *
     * @return les offres retirées
     */
    public List<Offer> removeClosedOffers() {
        List<Offer> removed = new ArrayList<>();
        Iterator<Offer> it = offersById.values().iterator();
        while (it.hasNext()) {
            Offer offer = it.next();
            if (!offer.isOpen()) {
                it.remove();
                sideOf(offer).remove(offer);
                removed.add(offer);
            }
        }
        return removed;
    }

    /**
     * @param offerId identifiant
     * @return l'offre si elle est dans le carnet
     */
    public Optional<Offer> findById(String offerId) {
        return Optional.ofNullable(offersById.get(offerId));
    }

    /**
     * @param offerId identifiant
     * @return {@code true} si l'offre est dans le carnet
     */
    public boolean contains(String offerId) {
        return offersById.containsKey(offerId);
    }

    /** @return les offres d'achat, par priorité (non modifiable) */
    public List<Offer> getBuyOffers() {
        return Collections.unmodifiableList(new ArrayList<>(buyOffers));
    }

    /** @return les offres de vente, par priorité (non modifiable) */
    public List<Offer> getSellOffers() {
        return Collections.unmodifiableList(new ArrayList<>(sellOffers));
    }

    /** @return toutes les offres du carnet : achats puis ventes, par priorité (non modifiable) */
    public List<Offer> getActiveOffers() {
        List<Offer> all = new ArrayList<>(buyOffers);
        all.addAll(sellOffers);
        return Collections.unmodifiableList(all);
    }

    /** @return les offres partiellement exécutées encore disponibles */
    public List<Offer> getPartiallyFilledOffers() {
        List<Offer> result = new ArrayList<>();
        for (Offer offer : getActiveOffers()) {
            if (offer.getStatus() == fr.ensta.agoraenergie.market.model.OfferStatus.PARTIALLY_FILLED) {
                result.add(offer);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * @param now instant de référence
     * @return les offres du carnet dont la date d'expiration est atteinte
     */
    public List<Offer> getExpiredOffers(Instant now) {
        List<Offer> result = new ArrayList<>();
        for (Offer offer : offersById.values()) {
            if (offer.isExpiredAt(now)) {
                result.add(offer);
            }
        }
        result.sort(Comparator.comparingLong(Offer::getSequence));
        return result;
    }

    /** @return le meilleur prix d'achat (le plus élevé) */
    public Optional<BigDecimal> getBestBid() {
        return buyOffers.isEmpty() ? Optional.<BigDecimal>empty() : Optional.of(buyOffers.first().getLimitPrice());
    }

    /** @return le meilleur prix de vente (le plus bas) */
    public Optional<BigDecimal> getBestAsk() {
        return sellOffers.isEmpty() ? Optional.<BigDecimal>empty() : Optional.of(sellOffers.first().getLimitPrice());
    }

    /** @return la demande totale restante (kWh) */
    public BigDecimal getTotalDemand() {
        return sumRemaining(buyOffers);
    }

    /** @return l'offre totale restante (kWh) */
    public BigDecimal getTotalSupply() {
        return sumRemaining(sellOffers);
    }

    /**
     * @param now            instant du calcul
     * @param lastTradePrice dernier prix d'échange, ou {@code null}
     * @return un instantané du carnet pour les stratégies tarifaires
     */
    public MarketContext createContext(Instant now, BigDecimal lastTradePrice) {
        return new MarketContext(now, getTotalDemand(), getTotalSupply(), getBestBid().orElse(null),
                getBestAsk().orElse(null), buyOffers.size(), sellOffers.size(), lastTradePrice);
    }

    /** @return le nombre d'offres dans le carnet */
    public int size() {
        return offersById.size();
    }

    /** @return {@code true} si le carnet est vide */
    public boolean isEmpty() {
        return offersById.isEmpty();
    }

    /** Vide le carnet (utilisé avant une reconstruction depuis le journal). */
    public void clear() {
        offersById.clear();
        buyOffers.clear();
        sellOffers.clear();
    }

    private TreeSet<Offer> sideOf(Offer offer) {
        return offer.isBuy() ? buyOffers : sellOffers;
    }

    private static BigDecimal sumRemaining(Iterable<Offer> offers) {
        BigDecimal total = BigDecimal.ZERO.setScale(Offer.QUANTITY_SCALE);
        for (Offer offer : offers) {
            total = total.add(offer.getRemainingQuantity());
        }
        return total;
    }
}
