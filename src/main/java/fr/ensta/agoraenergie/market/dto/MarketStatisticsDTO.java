package fr.ensta.agoraenergie.market.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Statistiques immuables du marché, destinées aux tableaux de bord (tuiles, graphiques).
 * Construites via {@link Builder}.
 */
public final class MarketStatisticsDTO {

    private final Instant computedAt;
    private final boolean running;
    private final String pricingStrategy;
    private final int activeBuyOffers;
    private final int activeSellOffers;
    private final int partiallyFilledOffers;
    private final BigDecimal totalDemand;
    private final BigDecimal totalSupply;
    private final BigDecimal bestBid;
    private final BigDecimal bestAsk;
    private final BigDecimal spread;
    private final long totalOffers;
    private final long filledOffers;
    private final long cancelledOffers;
    private final long expiredOffers;
    private final long executedTransactions;
    private final long failedTransactions;
    private final BigDecimal tradedEnergy;
    private final BigDecimal tradedValue;
    private final BigDecimal averagePrice;
    private final BigDecimal lastTradePrice;
    private final long historyEventCount;

    private MarketStatisticsDTO(Builder b) {
        this.computedAt = b.computedAt;
        this.running = b.running;
        this.pricingStrategy = b.pricingStrategy;
        this.activeBuyOffers = b.activeBuyOffers;
        this.activeSellOffers = b.activeSellOffers;
        this.partiallyFilledOffers = b.partiallyFilledOffers;
        this.totalDemand = b.totalDemand;
        this.totalSupply = b.totalSupply;
        this.bestBid = b.bestBid;
        this.bestAsk = b.bestAsk;
        this.spread = (b.bestBid != null && b.bestAsk != null) ? b.bestAsk.subtract(b.bestBid) : null;
        this.totalOffers = b.totalOffers;
        this.filledOffers = b.filledOffers;
        this.cancelledOffers = b.cancelledOffers;
        this.expiredOffers = b.expiredOffers;
        this.executedTransactions = b.executedTransactions;
        this.failedTransactions = b.failedTransactions;
        this.tradedEnergy = b.tradedEnergy;
        this.tradedValue = b.tradedValue;
        this.averagePrice = b.averagePrice;
        this.lastTradePrice = b.lastTradePrice;
        this.historyEventCount = b.historyEventCount;
    }

    /** @return un nouveau constructeur */
    public static Builder builder() {
        return new Builder();
    }

    /** @return l'instant du calcul */
    public Instant getComputedAt() {
        return computedAt;
    }

    /** @return {@code true} si le marché est démarré */
    public boolean isRunning() {
        return running;
    }

    /** @return la stratégie tarifaire active (description) */
    public String getPricingStrategy() {
        return pricingStrategy;
    }

    /** @return le nombre d'offres d'achat ouvertes */
    public int getActiveBuyOffers() {
        return activeBuyOffers;
    }

    /** @return le nombre d'offres de vente ouvertes */
    public int getActiveSellOffers() {
        return activeSellOffers;
    }

    /** @return le nombre d'offres partiellement exécutées encore ouvertes */
    public int getPartiallyFilledOffers() {
        return partiallyFilledOffers;
    }

    /** @return la demande restante (kWh) */
    public BigDecimal getTotalDemand() {
        return totalDemand;
    }

    /** @return l'offre restante (kWh) */
    public BigDecimal getTotalSupply() {
        return totalSupply;
    }

    /** @return le meilleur prix d'achat, ou {@code null} */
    public BigDecimal getBestBid() {
        return bestBid;
    }

    /** @return le meilleur prix de vente, ou {@code null} */
    public BigDecimal getBestAsk() {
        return bestAsk;
    }

    /** @return l'écart meilleur vendeur − meilleur acheteur, ou {@code null} */
    public BigDecimal getSpread() {
        return spread;
    }

    /** @return le nombre total d'offres connues (historique compris) */
    public long getTotalOffers() {
        return totalOffers;
    }

    /** @return le nombre d'offres entièrement exécutées */
    public long getFilledOffers() {
        return filledOffers;
    }

    /** @return le nombre d'offres annulées */
    public long getCancelledOffers() {
        return cancelledOffers;
    }

    /** @return le nombre d'offres expirées */
    public long getExpiredOffers() {
        return expiredOffers;
    }

    /** @return le nombre de transactions exécutées */
    public long getExecutedTransactions() {
        return executedTransactions;
    }

    /** @return le nombre de transactions annulées ou rejetées */
    public long getFailedTransactions() {
        return failedTransactions;
    }

    /** @return l'énergie totale échangée (kWh) */
    public BigDecimal getTradedEnergy() {
        return tradedEnergy;
    }

    /** @return la valeur totale échangée (EUR) */
    public BigDecimal getTradedValue() {
        return tradedValue;
    }

    /** @return le prix moyen pondéré par les volumes (EUR/kWh), ou {@code null} */
    public BigDecimal getAveragePrice() {
        return averagePrice;
    }

    /** @return le dernier prix d'échange, ou {@code null} */
    public BigDecimal getLastTradePrice() {
        return lastTradePrice;
    }

    /** @return le nombre d'événements du journal */
    public long getHistoryEventCount() {
        return historyEventCount;
    }

    @Override
    public String toString() {
        return "Statistiques{strategie=" + pricingStrategy + ", achats=" + activeBuyOffers + ", ventes="
                + activeSellOffers + ", demande=" + totalDemand + " kWh, offre=" + totalSupply
                + " kWh, transactions=" + executedTransactions + " (echecs " + failedTransactions
                + "), energie=" + tradedEnergy + " kWh, valeur=" + tradedValue + " EUR, prixMoyen="
                + averagePrice + ", evenements=" + historyEventCount + '}';
    }

    /**
     * Constructeur de {@link MarketStatisticsDTO}.
     */
    public static final class Builder {
        private Instant computedAt = Instant.now();
        private boolean running;
        private String pricingStrategy = "";
        private int activeBuyOffers;
        private int activeSellOffers;
        private int partiallyFilledOffers;
        private BigDecimal totalDemand = BigDecimal.ZERO;
        private BigDecimal totalSupply = BigDecimal.ZERO;
        private BigDecimal bestBid;
        private BigDecimal bestAsk;
        private long totalOffers;
        private long filledOffers;
        private long cancelledOffers;
        private long expiredOffers;
        private long executedTransactions;
        private long failedTransactions;
        private BigDecimal tradedEnergy = BigDecimal.ZERO;
        private BigDecimal tradedValue = BigDecimal.ZERO;
        private BigDecimal averagePrice;
        private BigDecimal lastTradePrice;
        private long historyEventCount;

        private Builder() {
        }

        /** @param v valeur @return ce constructeur */
        public Builder computedAt(Instant v) {
            computedAt = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder running(boolean v) {
            running = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder pricingStrategy(String v) {
            pricingStrategy = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder activeBuyOffers(int v) {
            activeBuyOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder activeSellOffers(int v) {
            activeSellOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder partiallyFilledOffers(int v) {
            partiallyFilledOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder totalDemand(BigDecimal v) {
            totalDemand = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder totalSupply(BigDecimal v) {
            totalSupply = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder bestBid(BigDecimal v) {
            bestBid = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder bestAsk(BigDecimal v) {
            bestAsk = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder totalOffers(long v) {
            totalOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder filledOffers(long v) {
            filledOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder cancelledOffers(long v) {
            cancelledOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder expiredOffers(long v) {
            expiredOffers = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder executedTransactions(long v) {
            executedTransactions = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder failedTransactions(long v) {
            failedTransactions = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder tradedEnergy(BigDecimal v) {
            tradedEnergy = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder tradedValue(BigDecimal v) {
            tradedValue = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder averagePrice(BigDecimal v) {
            averagePrice = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder lastTradePrice(BigDecimal v) {
            lastTradePrice = v;
            return this;
        }

        /** @param v valeur @return ce constructeur */
        public Builder historyEventCount(long v) {
            historyEventCount = v;
            return this;
        }

        /** @return les statistiques construites */
        public MarketStatisticsDTO build() {
            return new MarketStatisticsDTO(this);
        }
    }
}
