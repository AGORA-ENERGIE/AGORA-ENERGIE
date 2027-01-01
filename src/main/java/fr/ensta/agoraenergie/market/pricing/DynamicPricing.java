package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Tarification dynamique selon l'équilibre offre/demande.
 * <p>
 * <b>Formule</b> :
 * <pre>
 *   I     = (D − S) / (D + S)                    déséquilibre ∈ [−1, 1] (0 si carnet vide)
 *   p_brut = P_ref × (1 + α × I)
 *   borneBasse = max(P_min, Pv)      borneHaute = min(P_max, Pa)
 *   p = min(max(p_brut, borneBasse), borneHaute)
 * </pre>
 * avec {@code D} la demande totale restante (offres d'achat ouvertes, kWh), {@code S} l'offre
 * totale restante, {@code P_ref} le prix de référence, {@code α} la sensibilité, {@code Pv}/{@code Pa}
 * les limites du vendeur/de l'acheteur. Si {@code borneBasse > borneHaute} (les limites de la
 * paire sont hors du corridor {@code [P_min, P_max]}), la paire n'est pas tarifable.
 * <p>
 * <b>Hypothèse économique</b> : un excédent de demande fait monter le prix (signal de rareté),
 * un excédent d'offre le fait baisser, dans un corridor réglementé {@code [P_min, P_max]}.
 */
public final class DynamicPricing implements PricingStrategy {

    /** Nom de la stratégie. */
    public static final String NAME = "DYNAMIC";
    /** Paramètre : prix de référence. */
    public static final String PARAM_REFERENCE_PRICE = "referencePrice";
    /** Paramètre : sensibilité α. */
    public static final String PARAM_SENSITIVITY = "sensitivity";
    /** Paramètre : prix plancher. */
    public static final String PARAM_MIN_PRICE = "minPrice";
    /** Paramètre : prix plafond. */
    public static final String PARAM_MAX_PRICE = "maxPrice";

    private final BigDecimal referencePrice;
    private final BigDecimal sensitivity;
    private final BigDecimal minPrice;
    private final BigDecimal maxPrice;

    /**
     * @param referencePrice prix de référence (EUR/kWh, &gt; 0)
     * @param sensitivity    sensibilité au déséquilibre (&ge; 0)
     * @param minPrice       prix plancher (&gt; 0, &le; référence)
     * @param maxPrice       prix plafond (&ge; référence)
     * @throws IllegalArgumentException si les paramètres sont incohérents
     */
    public DynamicPricing(BigDecimal referencePrice, BigDecimal sensitivity, BigDecimal minPrice,
                          BigDecimal maxPrice) {
        if (referencePrice == null || sensitivity == null || minPrice == null || maxPrice == null) {
            throw new IllegalArgumentException("Tous les paramètres de DynamicPricing sont obligatoires");
        }
        if (referencePrice.signum() <= 0 || minPrice.signum() <= 0 || sensitivity.signum() < 0) {
            throw new IllegalArgumentException("Prix strictement positifs et sensibilité positive requis");
        }
        if (minPrice.compareTo(referencePrice) > 0 || maxPrice.compareTo(referencePrice) < 0) {
            throw new IllegalArgumentException("Il faut minPrice <= referencePrice <= maxPrice");
        }
        this.referencePrice = scale(referencePrice);
        this.sensitivity = sensitivity;
        this.minPrice = scale(minPrice);
        this.maxPrice = scale(maxPrice);
    }

    private static BigDecimal scale(BigDecimal value) {
        return value.setScale(Offer.PRICE_SCALE, RoundingMode.HALF_UP);
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public Optional<PriceQuote> computePrice(Offer buyOffer, Offer sellOffer, MarketContext context) {
        BigDecimal lower = minPrice.max(sellOffer.getLimitPrice());
        BigDecimal upper = maxPrice.min(buyOffer.getLimitPrice());
        if (lower.compareTo(upper) > 0) {
            return Optional.empty();
        }
        BigDecimal imbalance = context.getImbalance();
        BigDecimal raw = scale(referencePrice.multiply(BigDecimal.ONE.add(sensitivity.multiply(imbalance))));
        BigDecimal price = raw.max(lower).min(upper);
        String details = "Dynamique : I=(" + context.getTotalDemand().toPlainString() + "-"
                + context.getTotalSupply().toPlainString() + ")/(D+S)=" + imbalance.toPlainString()
                + ", p_brut=" + referencePrice.toPlainString() + "x(1+" + sensitivity.toPlainString() + "xI)="
                + raw.toPlainString() + ", bornes=[" + lower.toPlainString() + ";" + upper.toPlainString()
                + "], p=" + price.toPlainString() + " EUR/kWh";
        return Optional.of(new PriceQuote(price, NAME, details));
    }

    @Override
    public Map<String, String> getParameters() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(PARAM_REFERENCE_PRICE, referencePrice.toPlainString());
        params.put(PARAM_SENSITIVITY, sensitivity.toPlainString());
        params.put(PARAM_MIN_PRICE, minPrice.toPlainString());
        params.put(PARAM_MAX_PRICE, maxPrice.toPlainString());
        return Collections.unmodifiableMap(params);
    }

    /** @return le prix de référence */
    public BigDecimal getReferencePrice() {
        return referencePrice;
    }

    /** @return la sensibilité α */
    public BigDecimal getSensitivity() {
        return sensitivity;
    }

    /** @return le prix plancher */
    public BigDecimal getMinPrice() {
        return minPrice;
    }

    /** @return le prix plafond */
    public BigDecimal getMaxPrice() {
        return maxPrice;
    }
}
