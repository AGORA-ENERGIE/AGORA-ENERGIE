package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.pricing.PriceQuote;
import fr.ensta.agoraenergie.market.pricing.PricingStrategy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Moteur d'appariement (recherche des correspondances uniquement, sans aucun effet de bord).
 * <p>
 * L'exécution financière et énergétique est déléguée à {@link TransactionExecutor} : ce moteur
 * ne modifie ni les offres, ni les soldes, ni le carnet.
 *
 * <h2>Algorithme (double enchère continue, priorité prix-temps)</h2>
 * <pre>
 * pour chaque offre d'achat A, par priorité (prix décroissant, FIFO) :
 *     si A n'est pas négociable (clôturée ou expirée) : passer
 *     pour chaque offre de vente V, par priorité (prix croissant, FIFO) :
 *         si prix(V) &gt; prix(A) : arrêter (aucune vente suivante n'est compatible)
 *         si V non négociable, même participant que A, ou paire exclue : passer
 *         prix = stratégie.computePrice(A, V, contexte) ; si vide : passer
 *         retourner Match(A, V, min(restant(A), restant(V)), prix)
 * retourner aucun appariement
 * </pre>
 * Le marché appelle ce moteur en boucle tant qu'un appariement est trouvé : une même offre peut
 * ainsi participer à plusieurs transactions successives (exécutions partielles).
 */
public final class MatchingEngine {

    /**
     * Teste la compatibilité de deux offres, indépendamment de la stratégie tarifaire.
     *
     * @param buy  offre d'achat
     * @param sell offre de vente
     * @param now  instant de référence
     * @return {@code true} si les sens sont corrects, les offres négociables, les participants
     * différents et {@code prixAcheteur >= prixVendeur}
     */
    public boolean isCompatible(Offer buy, Offer sell, Instant now) {
        return buy.isBuy() && sell.isSell()
                && buy.isTradableAt(now) && sell.isTradableAt(now)
                && !buy.getParticipantId().equals(sell.getParticipantId())
                && buy.getLimitPrice().compareTo(sell.getLimitPrice()) >= 0;
    }

    /**
     * @param buy  offre d'achat
     * @param book carnet d'ordres
     * @param now  instant de référence
     * @return les offres de vente compatibles avec {@code buy}, par priorité
     */
    public List<Offer> findCompatibleSellOffers(Offer buy, OrderBook book, Instant now) {
        List<Offer> result = new ArrayList<>();
        for (Offer sell : book.getSellOffers()) {
            if (isCompatible(buy, sell, now)) {
                result.add(sell);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * @param sell offre de vente
     * @param book carnet d'ordres
     * @param now  instant de référence
     * @return les offres d'achat compatibles avec {@code sell}, par priorité
     */
    public List<Offer> findCompatibleBuyOffers(Offer sell, OrderBook book, Instant now) {
        List<Offer> result = new ArrayList<>();
        for (Offer buy : book.getBuyOffers()) {
            if (isCompatible(buy, sell, now)) {
                result.add(buy);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Recherche le prochain appariement selon les priorités du carnet.
     *
     * @param book          carnet d'ordres
     * @param strategy      stratégie tarifaire active
     * @param context       état du marché
     * @param excludedPairs clés de paires à ignorer (échecs précédents du cycle courant)
     * @return le meilleur appariement, ou vide s'il n'en existe aucun
     */
    public Optional<Match> findNextMatch(OrderBook book, PricingStrategy strategy, MarketContext context,
                                         Set<String> excludedPairs) {
        Instant now = context.getTimestamp();
        List<Offer> sells = book.getSellOffers();
        for (Offer buy : book.getBuyOffers()) {
            if (!buy.isTradableAt(now)) {
                continue;
            }
            for (Offer sell : sells) {
                if (sell.getLimitPrice().compareTo(buy.getLimitPrice()) > 0) {
                    break;
                }
                if (!isCompatible(buy, sell, now) || excludedPairs.contains(pairKey(buy, sell))) {
                    continue;
                }
                Optional<PriceQuote> quote = strategy.computePrice(buy, sell, context);
                if (quote.isPresent() && PricingStrategy.isWithinLimits(quote.get().getPrice(), buy, sell)) {
                    BigDecimal quantity = buy.getRemainingQuantity().min(sell.getRemainingQuantity());
                    return Optional.of(new Match(buy, sell, quantity, quote.get()));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * @param buy  offre d'achat
     * @param sell offre de vente
     * @return la clé unique de la paire
     */
    public static String pairKey(Offer buy, Offer sell) {
        return buy.getId() + "|" + sell.getId();
    }
}
