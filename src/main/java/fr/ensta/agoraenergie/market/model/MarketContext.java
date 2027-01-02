package fr.ensta.agoraenergie.market.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Instantané immuable de l'état du marché transmis aux stratégies tarifaires.
 * <p>
 * Contient la demande et l'offre totales restantes dans le carnet, les meilleurs prix
 * et le dernier prix d'échange. Il permet aux stratégies (notamment {@code DynamicPricing})
 * de calculer un prix sans dépendre du carnet d'ordres lui-même.
 */
public final class MarketContext {

    private final Instant timestamp;
    private final BigDecimal totalDemand;
    private final BigDecimal totalSupply;
    private final BigDecimal bestBid;
    private final BigDecimal bestAsk;
    private final int buyOfferCount;
    private final int sellOfferCount;
    private final BigDecimal lastTradePrice;

    /**
     * @param timestamp      instant du calcul
     * @param totalDemand    somme des quantités restantes des offres d'achat ouvertes (kWh)
     * @param totalSupply    somme des quantités restantes des offres de vente ouvertes (kWh)
     * @param bestBid        meilleur prix d'achat, ou {@code null}
     * @param bestAsk        meilleur prix de vente, ou {@code null}
     * @param buyOfferCount  nombre d'offres d'achat ouvertes
     * @param sellOfferCount nombre d'offres de vente ouvertes
     * @param lastTradePrice dernier prix d'échange, ou {@code null}
     */
    public MarketContext(Instant timestamp, BigDecimal totalDemand, BigDecimal totalSupply, BigDecimal bestBid,
                         BigDecimal bestAsk, int buyOfferCount, int sellOfferCount, BigDecimal lastTradePrice) {
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        this.totalDemand = Objects.requireNonNull(totalDemand, "totalDemand");
        this.totalSupply = Objects.requireNonNull(totalSupply, "totalSupply");
        this.bestBid = bestBid;
        this.bestAsk = bestAsk;
        this.buyOfferCount = buyOfferCount;
        this.sellOfferCount = sellOfferCount;
        this.lastTradePrice = lastTradePrice;
    }

    /**
     * Déséquilibre normalisé entre demande (D) et offre (S) :
     * {@code (D - S) / (D + S)}, compris entre -1 (excédent d'offre) et +1 (excédent de demande).
     * Vaut 0 si le carnet est vide.
     *
     * @return le déséquilibre arrondi à 6 décimales
     */
    public BigDecimal getImbalance() {
        BigDecimal sum = totalDemand.add(totalSupply);
        if (sum.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return totalDemand.subtract(totalSupply).divide(sum, 6, RoundingMode.HALF_UP);
    }

    /** @return l'instant du calcul */
    public Instant getTimestamp() {
        return timestamp;
    }

    /** @return la demande totale restante (kWh) */
    public BigDecimal getTotalDemand() {
        return totalDemand;
    }

    /** @return l'offre totale restante (kWh) */
    public BigDecimal getTotalSupply() {
        return totalSupply;
    }

    /** @return le meilleur prix d'achat (le plus élevé) */
    public Optional<BigDecimal> getBestBid() {
        return Optional.ofNullable(bestBid);
    }

    /** @return le meilleur prix de vente (le plus bas) */
    public Optional<BigDecimal> getBestAsk() {
        return Optional.ofNullable(bestAsk);
    }

    /** @return le nombre d'offres d'achat ouvertes */
    public int getBuyOfferCount() {
        return buyOfferCount;
    }

    /** @return le nombre d'offres de vente ouvertes */
    public int getSellOfferCount() {
        return sellOfferCount;
    }

    /** @return le dernier prix d'échange connu */
    public Optional<BigDecimal> getLastTradePrice() {
        return Optional.ofNullable(lastTradePrice);
    }
}
