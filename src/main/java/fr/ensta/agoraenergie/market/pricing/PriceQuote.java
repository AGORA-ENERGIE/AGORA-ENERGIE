package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Prix calculé par une stratégie tarifaire, accompagné de son explication (conservée
 * dans la transaction et dans le journal pour la traçabilité).
 */
public final class PriceQuote {

    private final BigDecimal price;
    private final String strategyName;
    private final String details;

    /**
     * @param price        prix unitaire (arrondi à 4 décimales, HALF_UP)
     * @param strategyName nom de la stratégie
     * @param details      explication du calcul
     */
    public PriceQuote(BigDecimal price, String strategyName, String details) {
        this.price = Objects.requireNonNull(price, "price").setScale(Offer.PRICE_SCALE, RoundingMode.HALF_UP);
        this.strategyName = Objects.requireNonNull(strategyName, "strategyName");
        this.details = details == null ? "" : details;
    }

    /** @return le prix unitaire (EUR/kWh) */
    public BigDecimal getPrice() {
        return price;
    }

    /** @return le nom de la stratégie */
    public String getStrategyName() {
        return strategyName;
    }

    /** @return l'explication du calcul */
    public String getDetails() {
        return details;
    }

    @Override
    public String toString() {
        return strategyName + " " + price.toPlainString() + " (" + details + ")";
    }
}
