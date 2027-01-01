package fr.ensta.agoraenergie.market.model;

/**
 * Sens d'une offre sur le marché.
 */
public enum OfferType {
    /** Offre d'achat d'énergie : le prix est un prix <em>maximum</em> par kWh. */
    BUY,
    /** Offre de vente d'énergie : le prix est un prix <em>minimum</em> par kWh. */
    SELL;

    /**
     * @return le sens opposé (contrepartie recherchée par le moteur d'appariement)
     */
    public OfferType opposite() {
        return this == BUY ? SELL : BUY;
    }
}
