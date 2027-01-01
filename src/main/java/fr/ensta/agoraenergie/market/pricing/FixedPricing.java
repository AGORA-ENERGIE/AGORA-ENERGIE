package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

/**
 * Tarification à prix communautaire fixe.
 * <p>
 * <b>Formule</b> : {@code p = P_communautaire}.
 * <p>
 * <b>Hypothèse économique</b> : la communauté fixe un tarif unique et stable, connu de tous.
 * Le prix doit respecter les limites des deux offres ({@code prixVendeur <= P <= prixAcheteur}) ;
 * sinon la paire n'est pas appariée (un acheteur ne paie jamais plus que son maximum, un
 * vendeur ne vend jamais sous son minimum).
 */
public final class FixedPricing implements PricingStrategy {

    /** Nom de la stratégie. */
    public static final String NAME = "FIXED";
    /** Nom du paramètre de prix communautaire. */
    public static final String PARAM_COMMUNITY_PRICE = "communityPrice";

    private final BigDecimal communityPrice;

    /**
     * @param communityPrice prix communautaire en EUR/kWh (strictement positif)
     * @throws IllegalArgumentException si le prix est absent ou non positif
     */
    public FixedPricing(BigDecimal communityPrice) {
        if (communityPrice == null || communityPrice.signum() <= 0) {
            throw new IllegalArgumentException("Le prix communautaire doit être strictement positif");
        }
        this.communityPrice = communityPrice.setScale(Offer.PRICE_SCALE, RoundingMode.HALF_UP);
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public Optional<PriceQuote> computePrice(Offer buyOffer, Offer sellOffer, MarketContext context) {
        if (!PricingStrategy.isWithinLimits(communityPrice, buyOffer, sellOffer)) {
            return Optional.empty();
        }
        return Optional.of(new PriceQuote(communityPrice, NAME,
                "Prix communautaire fixe p = " + communityPrice.toPlainString() + " EUR/kWh"));
    }

    @Override
    public Map<String, String> getParameters() {
        return Collections.singletonMap(PARAM_COMMUNITY_PRICE, communityPrice.toPlainString());
    }

    /** @return le prix communautaire */
    public BigDecimal getCommunityPrice() {
        return communityPrice;
    }
}
