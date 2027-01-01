package fr.ensta.agoraenergie.market.ports;

import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.model.OfferStatus;

/**
 * Observateur des événements du marché (patron <em>Observer</em>).
 * <p>
 * Toutes les méthodes ont une implémentation vide par défaut : un observateur ne redéfinit
 * que celles qui l'intéressent. Les données transmises sont des DTO immuables, indépendants de
 * JavaFX, qui peuvent être transférés sans risque vers un autre thread.
 * <p>
 * <b>Thread</b> : les notifications sont émises de manière synchrone sur le thread qui a
 * réalisé l'opération de marché (souvent un thread de fond). Une interface JavaFX doit donc
 * utiliser {@code Platform.runLater(...)} avant de modifier des composants graphiques.
 * Une exception levée par un observateur est journalisée (log) mais n'interrompt jamais le marché.
 */
public interface MarketEventListener {

    /**
     * Une nouvelle offre a été publiée.
     *
     * @param offer l'offre créée
     */
    default void onOfferCreated(OfferDTO offer) {
    }

    /**
     * Le statut d'une offre a changé (exécution partielle/totale, annulation, expiration).
     *
     * @param offer          l'offre après modification
     * @param previousStatus le statut précédent
     */
    default void onOfferStatusChanged(OfferDTO offer, OfferStatus previousStatus) {
    }

    /**
     * Une offre a été annulée.
     *
     * @param offer l'offre annulée
     */
    default void onOfferCancelled(OfferDTO offer) {
    }

    /**
     * Une transaction a été exécutée.
     *
     * @param transaction la transaction exécutée
     */
    default void onTransactionExecuted(TransactionDTO transaction) {
    }

    /**
     * Une transaction a été annulée ou rejetée par le réseau.
     *
     * @param transaction la transaction refusée
     * @param reason      le motif
     */
    default void onTransactionRejected(TransactionDTO transaction, String reason) {
    }

    /**
     * La stratégie tarifaire a changé.
     *
     * @param previousStrategy ancienne stratégie (description)
     * @param newStrategy      nouvelle stratégie (description)
     */
    default void onPricingStrategyChanged(String previousStrategy, String newStrategy) {
    }

    /**
     * Notification générique : appelée pour <em>chaque</em> événement écrit dans le journal.
     *
     * @param event l'entrée d'historique
     */
    default void onMarketEvent(MarketHistoryDTO event) {
    }
}
