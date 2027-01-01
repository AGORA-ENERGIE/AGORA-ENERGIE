package fr.ensta.agoraenergie.market.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Configuration immuable du marché, persistée dans {@code market-config.json}.
 * <p>
 * Chaque modification produit une nouvelle instance (méthodes {@code with...}) et est
 * également tracée dans le journal ({@code CONFIGURATION_CHANGED} ou
 * {@code PRICING_STRATEGY_CHANGED}), si bien qu'aucune configuration passée n'est perdue.
 *
 * <ul>
 *     <li>{@code pricingStrategy} / {@code pricingParameters} : stratégie tarifaire active ;</li>
 *     <li>{@code defaultOfferValidity} : durée de validité appliquée quand l'appelant n'en précise pas ;</li>
 *     <li>{@code maxOfferPrice} : prix limite maximal accepté (garde-fou contre les saisies aberrantes) ;</li>
 *     <li>{@code checkResourcesOnSubmission} : vérifier le solde (achat) ou l'énergie (vente) dès la soumission ;</li>
 *     <li>{@code autoMatchOnSubmit} : lancer automatiquement l'appariement après chaque nouvelle offre.</li>
 * </ul>
 */
public final class MarketConfiguration {

    /** Validité par défaut d'une offre : 24 heures. */
    public static final Duration DEFAULT_OFFER_VALIDITY = Duration.ofHours(24);
    /** Prix limite maximal par défaut : 5 EUR/kWh. */
    public static final BigDecimal DEFAULT_MAX_OFFER_PRICE = new BigDecimal("5.0000");
    /** Stratégie par défaut : enchère au prix médian. */
    public static final String DEFAULT_PRICING_STRATEGY = "AUCTION";

    /** Clé : nom de la stratégie. */
    public static final String KEY_PRICING_STRATEGY = "pricingStrategy";
    /** Préfixe des clés de paramètres tarifaires dans la forme « à plat ». */
    public static final String KEY_PRICING_PREFIX = "pricing.";
    /** Clé : validité par défaut (ISO-8601, ex. PT24H). */
    public static final String KEY_DEFAULT_OFFER_VALIDITY = "defaultOfferValidity";
    /** Clé : prix maximal. */
    public static final String KEY_MAX_OFFER_PRICE = "maxOfferPrice";
    /** Clé : vérification des ressources à la soumission. */
    public static final String KEY_CHECK_RESOURCES = "checkResourcesOnSubmission";
    /** Clé : appariement automatique. */
    public static final String KEY_AUTO_MATCH = "autoMatchOnSubmit";

    private final String pricingStrategyName;
    private final Map<String, String> pricingParameters;
    private final Duration defaultOfferValidity;
    private final BigDecimal maxOfferPrice;
    private final boolean checkResourcesOnSubmission;
    private final boolean autoMatchOnSubmit;

    /**
     * @param pricingStrategyName        nom de la stratégie tarifaire
     * @param pricingParameters          paramètres de la stratégie
     * @param defaultOfferValidity       validité par défaut (strictement positive)
     * @param maxOfferPrice              prix limite maximal (strictement positif)
     * @param checkResourcesOnSubmission vérifier solde/énergie dès la soumission
     * @param autoMatchOnSubmit          appariement automatique après chaque offre
     */
    public MarketConfiguration(String pricingStrategyName, Map<String, String> pricingParameters,
                               Duration defaultOfferValidity, BigDecimal maxOfferPrice,
                               boolean checkResourcesOnSubmission, boolean autoMatchOnSubmit) {
        if (pricingStrategyName == null || pricingStrategyName.trim().isEmpty()) {
            throw new IllegalArgumentException("Nom de stratégie tarifaire obligatoire");
        }
        this.pricingStrategyName = pricingStrategyName.trim().toUpperCase(java.util.Locale.ROOT);
        this.pricingParameters = Collections.unmodifiableMap(new TreeMap<>(
                pricingParameters == null ? Collections.<String, String>emptyMap() : pricingParameters));
        this.defaultOfferValidity = Objects.requireNonNull(defaultOfferValidity, "defaultOfferValidity");
        if (defaultOfferValidity.isZero() || defaultOfferValidity.isNegative()) {
            throw new IllegalArgumentException("La validité par défaut doit être strictement positive");
        }
        this.maxOfferPrice = Objects.requireNonNull(maxOfferPrice, "maxOfferPrice");
        if (maxOfferPrice.signum() <= 0) {
            throw new IllegalArgumentException("Le prix maximal doit être strictement positif");
        }
        this.checkResourcesOnSubmission = checkResourcesOnSubmission;
        this.autoMatchOnSubmit = autoMatchOnSubmit;
    }

    /**
     * @return la configuration par défaut : enchère k = 0.5, validité 24 h, prix max 5 EUR/kWh,
     * vérification des ressources activée, appariement manuel
     */
    public static MarketConfiguration defaults() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("k", "0.5");
        return new MarketConfiguration(DEFAULT_PRICING_STRATEGY, params, DEFAULT_OFFER_VALIDITY,
                DEFAULT_MAX_OFFER_PRICE, true, false);
    }

    /**
     * @param name       nom de la stratégie
     * @param parameters paramètres
     * @return une copie avec la stratégie modifiée
     */
    public MarketConfiguration withPricingStrategy(String name, Map<String, String> parameters) {
        return new MarketConfiguration(name, parameters, defaultOfferValidity, maxOfferPrice,
                checkResourcesOnSubmission, autoMatchOnSubmit);
    }

    /**
     * @param validity nouvelle validité par défaut
     * @return une copie modifiée
     */
    public MarketConfiguration withDefaultOfferValidity(Duration validity) {
        return new MarketConfiguration(pricingStrategyName, pricingParameters, validity, maxOfferPrice,
                checkResourcesOnSubmission, autoMatchOnSubmit);
    }

    /**
     * @param price nouveau prix maximal
     * @return une copie modifiée
     */
    public MarketConfiguration withMaxOfferPrice(BigDecimal price) {
        return new MarketConfiguration(pricingStrategyName, pricingParameters, defaultOfferValidity, price,
                checkResourcesOnSubmission, autoMatchOnSubmit);
    }

    /**
     * @param check nouvelle valeur
     * @return une copie modifiée
     */
    public MarketConfiguration withCheckResourcesOnSubmission(boolean check) {
        return new MarketConfiguration(pricingStrategyName, pricingParameters, defaultOfferValidity, maxOfferPrice,
                check, autoMatchOnSubmit);
    }

    /**
     * @param autoMatch nouvelle valeur
     * @return une copie modifiée
     */
    public MarketConfiguration withAutoMatchOnSubmit(boolean autoMatch) {
        return new MarketConfiguration(pricingStrategyName, pricingParameters, defaultOfferValidity, maxOfferPrice,
                checkResourcesOnSubmission, autoMatch);
    }

    /**
     * @return la configuration « à plat » (clés textuelles), utilisée dans le journal
     */
    public Map<String, String> toMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put(KEY_PRICING_STRATEGY, pricingStrategyName);
        for (Map.Entry<String, String> e : pricingParameters.entrySet()) {
            map.put(KEY_PRICING_PREFIX + e.getKey(), e.getValue());
        }
        map.put(KEY_DEFAULT_OFFER_VALIDITY, defaultOfferValidity.toString());
        map.put(KEY_MAX_OFFER_PRICE, maxOfferPrice.toPlainString());
        map.put(KEY_CHECK_RESOURCES, String.valueOf(checkResourcesOnSubmission));
        map.put(KEY_AUTO_MATCH, String.valueOf(autoMatchOnSubmit));
        return Collections.unmodifiableMap(map);
    }

    /** @return le nom de la stratégie tarifaire */
    public String getPricingStrategyName() {
        return pricingStrategyName;
    }

    /** @return les paramètres de la stratégie (non modifiables) */
    public Map<String, String> getPricingParameters() {
        return pricingParameters;
    }

    /** @return la validité par défaut des offres */
    public Duration getDefaultOfferValidity() {
        return defaultOfferValidity;
    }

    /** @return le prix limite maximal accepté */
    public BigDecimal getMaxOfferPrice() {
        return maxOfferPrice;
    }

    /** @return {@code true} si solde/énergie sont vérifiés à la soumission */
    public boolean isCheckResourcesOnSubmission() {
        return checkResourcesOnSubmission;
    }

    /** @return {@code true} si l'appariement est déclenché après chaque nouvelle offre */
    public boolean isAutoMatchOnSubmit() {
        return autoMatchOnSubmit;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MarketConfiguration)) {
            return false;
        }
        MarketConfiguration that = (MarketConfiguration) o;
        return checkResourcesOnSubmission == that.checkResourcesOnSubmission
                && autoMatchOnSubmit == that.autoMatchOnSubmit
                && pricingStrategyName.equals(that.pricingStrategyName)
                && pricingParameters.equals(that.pricingParameters)
                && defaultOfferValidity.equals(that.defaultOfferValidity)
                && maxOfferPrice.compareTo(that.maxOfferPrice) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(pricingStrategyName, pricingParameters, defaultOfferValidity,
                maxOfferPrice.stripTrailingZeros(), checkResourcesOnSubmission, autoMatchOnSubmit);
    }

    @Override
    public String toString() {
        return "MarketConfiguration" + toMap();
    }
}
