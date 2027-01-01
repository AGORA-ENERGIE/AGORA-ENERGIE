package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * Stratégie de calcul du prix d'une transaction (patron de conception <em>Strategy</em>).
 * <p>
 * {@code EnergyMarket} ne connaît que cette interface : les stratégies sont interchangeables
 * à chaud ({@code EnergyMarket#setPricingStrategy}) sans modifier le moteur (principe
 * ouvert/fermé). Une nouvelle stratégie s'ajoute en implémentant cette interface et, si elle
 * doit être restaurée depuis {@code market-config.json}, en l'enregistrant dans
 * {@link PricingStrategies}.
 * <p>
 * <b>Contrat</b> : le prix retourné doit toujours être compris entre le prix minimum du
 * vendeur et le prix maximum de l'acheteur (bornes incluses), avec 4 décimales. Si la
 * stratégie ne peut pas produire un tel prix pour la paire, elle retourne
 * {@link Optional#empty()} et la paire n'est pas appariée.
 */
public interface PricingStrategy {

    /**
     * @return le nom stable de la stratégie (ex. {@code FIXED}, {@code AUCTION}, {@code DYNAMIC})
     */
    String getName();

    /**
     * Calcule le prix unitaire d'un échange entre deux offres compatibles.
     *
     * @param buyOffer  offre d'achat (prix maximum)
     * @param sellOffer offre de vente (prix minimum)
     * @param context   état du marché au moment du calcul
     * @return le prix et son explication, ou vide si la stratégie ne peut pas tarifer la paire
     */
    Optional<PriceQuote> computePrice(Offer buyOffer, Offer sellOffer, MarketContext context);

    /**
     * @return les paramètres de la stratégie (persistés dans la configuration)
     */
    Map<String, String> getParameters();

    /**
     * @return une description lisible de la stratégie et de ses paramètres
     */
    default String describe() {
        return getName() + getParameters();
    }

    /**
     * Vérifie qu'un prix respecte les limites des deux offres.
     *
     * @param price     prix candidat
     * @param buyOffer  offre d'achat
     * @param sellOffer offre de vente
     * @return {@code true} si {@code prixVendeur <= price <= prixAcheteur}
     */
    static boolean isWithinLimits(BigDecimal price, Offer buyOffer, Offer sellOffer) {
        return price != null
                && price.compareTo(sellOffer.getLimitPrice()) >= 0
                && price.compareTo(buyOffer.getLimitPrice()) <= 0;
    }
}
