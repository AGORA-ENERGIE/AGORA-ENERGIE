package fr.ensta.agoraenergie.market.pricing;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Fabrique des stratégies tarifaires à partir de leur nom et de leurs paramètres textuels
 * (utilisée pour restaurer la stratégie active depuis {@code market-config.json}).
 */
public final class PricingStrategies {

    private static final Map<String, Function<Map<String, String>, PricingStrategy>> CUSTOM = new ConcurrentHashMap<>();

    private PricingStrategies() {
    }

    /**
     * Déclare une stratégie personnalisée, pour qu'elle puisse être restaurée au redémarrage.
     * À appeler avant {@code MarketService.start()}, à chaque lancement de l'application.
     *
     * @param name    nom retourné par {@link PricingStrategy#getName()} (insensible à la casse)
     * @param factory fabrique recevant les paramètres de {@link PricingStrategy#getParameters()}
     * @throws IllegalArgumentException si le nom est vide ou réservé à une stratégie fournie
     */
    public static void register(String name, Function<Map<String, String>, PricingStrategy> factory) {
        Objects.requireNonNull(factory, "factory");
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Nom de stratégie absent");
        }
        String key = name.trim().toUpperCase(Locale.ROOT);
        if (key.equals(FixedPricing.NAME) || key.equals(AuctionPricing.NAME) || key.equals(DynamicPricing.NAME)) {
            throw new IllegalArgumentException("Nom réservé à une stratégie fournie : " + key);
        }
        CUSTOM.put(key, factory);
    }

    /**
     * @return la stratégie par défaut : {@link AuctionPricing} au prix médian (k = 0.5)
     */
    public static PricingStrategy defaultStrategy() {
        return new AuctionPricing();
    }

    /**
     * Crée une stratégie.
     *
     * @param name       {@code FIXED}, {@code AUCTION}, {@code DYNAMIC} ou un nom déclaré par {@link #register}
     *                   (insensible à la casse)
     * @param parameters paramètres textuels (voir les constantes {@code PARAM_*} de chaque stratégie)
     * @return la stratégie
     * @throws IllegalArgumentException si le nom est inconnu ou un paramètre absent/invalide
     */
    public static PricingStrategy create(String name, Map<String, String> parameters) {
        if (name == null) {
            throw new IllegalArgumentException("Nom de stratégie absent");
        }
        switch (name.trim().toUpperCase(Locale.ROOT)) {
            case FixedPricing.NAME:
                return new FixedPricing(decimal(parameters, FixedPricing.PARAM_COMMUNITY_PRICE, null));
            case AuctionPricing.NAME:
                return new AuctionPricing(decimal(parameters, AuctionPricing.PARAM_K, "0.5"));
            case DynamicPricing.NAME:
                return new DynamicPricing(
                        decimal(parameters, DynamicPricing.PARAM_REFERENCE_PRICE, null),
                        decimal(parameters, DynamicPricing.PARAM_SENSITIVITY, null),
                        decimal(parameters, DynamicPricing.PARAM_MIN_PRICE, null),
                        decimal(parameters, DynamicPricing.PARAM_MAX_PRICE, null));
            default:
                Function<Map<String, String>, PricingStrategy> factory = CUSTOM.get(name.trim().toUpperCase(Locale.ROOT));
                if (factory == null) {
                    throw new IllegalArgumentException("Stratégie tarifaire inconnue : " + name
                            + " (une stratégie personnalisée doit être déclarée avec PricingStrategies.register)");
                }
                return factory.apply(parameters);
        }
    }

    private static BigDecimal decimal(Map<String, String> parameters, String key, String defaultValue) {
        String value = parameters == null ? null : parameters.get(key);
        if (value == null) {
            value = defaultValue;
        }
        if (value == null) {
            throw new IllegalArgumentException("Paramètre tarifaire obligatoire absent : " + key);
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Paramètre tarifaire invalide " + key + "=" + value, e);
        }
    }
}
