package fr.ensta.agoraenergie.market.pricing;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;

/**
 * Tarification par enchère double (« k-double auction »).
 * <p>
 * <b>Formule</b> : {@code p = Pv + k × (Pa − Pv)} avec {@code Pv} le prix minimum du vendeur,
 * {@code Pa} le prix maximum de l'acheteur et {@code k ∈ [0, 1]}. Arrondi à 4 décimales (HALF_UP).
 * <ul>
 *     <li>{@code k = 0.5} (défaut) : prix médian, le surplus de l'échange est partagé équitablement ;</li>
 *     <li>{@code k = 0} : prix du vendeur (tout le surplus va à l'acheteur) ;</li>
 *     <li>{@code k = 1} : prix de l'acheteur (tout le surplus va au vendeur).</li>
 * </ul>
 * <b>Déterminisme</b> : le prix ne dépend que des deux offres appariées et de {@code k} ;
 * il est toujours compris dans {@code [Pv, Pa]} dès que les offres sont compatibles.
 */
public final class AuctionPricing implements PricingStrategy {

    /** Nom de la stratégie. */
    public static final String NAME = "AUCTION";
    /** Nom du paramètre de partage du surplus. */
    public static final String PARAM_K = "k";

    private final BigDecimal k;

    /** Crée une enchère au prix médian ({@code k = 0.5}). */
    public AuctionPricing() {
        this(new BigDecimal("0.5"));
    }

    /**
     * @param k coefficient de partage du surplus, dans {@code [0, 1]}
     * @throws IllegalArgumentException si {@code k} est hors de {@code [0, 1]}
     */
    public AuctionPricing(BigDecimal k) {
        if (k == null || k.signum() < 0 || k.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Le coefficient k doit être compris entre 0 et 1");
        }
        this.k = k;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public Optional<PriceQuote> computePrice(Offer buyOffer, Offer sellOffer, MarketContext context) {
        BigDecimal pa = buyOffer.getLimitPrice();
        BigDecimal pv = sellOffer.getLimitPrice();
        if (pa.compareTo(pv) < 0) {
            return Optional.empty();
        }
        BigDecimal price = pv.add(k.multiply(pa.subtract(pv))).setScale(Offer.PRICE_SCALE, RoundingMode.HALF_UP);
        return Optional.of(new PriceQuote(price, NAME, "Enchère k=" + k.toPlainString() + " : p = "
                + pv.toPlainString() + " + " + k.toPlainString() + " x (" + pa.toPlainString() + " - "
                + pv.toPlainString() + ") = " + price.toPlainString() + " EUR/kWh"));
    }

    @Override
    public Map<String, String> getParameters() {
        return Collections.singletonMap(PARAM_K, k.toPlainString());
    }

    /** @return le coefficient de partage {@code k} */
    public BigDecimal getK() {
        return k;
    }
}
