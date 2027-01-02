package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.pricing.PriceQuote;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Appariement trouvé par le {@link MatchingEngine} : une offre d'achat, une offre de vente,
 * la quantité échangeable et le prix calculé. Aucune exécution n'a encore eu lieu.
 */
public final class Match {

    private final Offer buyOffer;
    private final Offer sellOffer;
    private final BigDecimal quantity;
    private final PriceQuote quote;

    /**
     * @param buyOffer  offre d'achat
     * @param sellOffer offre de vente
     * @param quantity  quantité échangeable = min(restant achat, restant vente)
     * @param quote     prix calculé par la stratégie tarifaire
     */
    public Match(Offer buyOffer, Offer sellOffer, BigDecimal quantity, PriceQuote quote) {
        this.buyOffer = Objects.requireNonNull(buyOffer, "buyOffer");
        this.sellOffer = Objects.requireNonNull(sellOffer, "sellOffer");
        this.quantity = Objects.requireNonNull(quantity, "quantity");
        this.quote = Objects.requireNonNull(quote, "quote");
    }

    /** @return l'offre d'achat */
    public Offer getBuyOffer() {
        return buyOffer;
    }

    /** @return l'offre de vente */
    public Offer getSellOffer() {
        return sellOffer;
    }

    /** @return la quantité échangeable (kWh) */
    public BigDecimal getQuantity() {
        return quantity;
    }

    /** @return le prix calculé */
    public PriceQuote getQuote() {
        return quote;
    }

    /** @return la clé de la paire (utilisée pour exclure une paire en échec) */
    public String getPairKey() {
        return MatchingEngine.pairKey(buyOffer, sellOffer);
    }

    @Override
    public String toString() {
        return "Match{" + buyOffer.getId() + " x " + sellOffer.getId() + ", " + quantity.toPlainString()
                + " kWh @ " + quote.getPrice().toPlainString() + '}';
    }
}
