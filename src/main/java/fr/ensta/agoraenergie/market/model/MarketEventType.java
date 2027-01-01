package fr.ensta.agoraenergie.market.model;

/**
 * Types d'événements enregistrés dans le journal append-only {@code market-history.jsonl}.
 */
public enum MarketEventType {

    // ----- Offres -----
    /** Offre acceptée et publiée dans le carnet. */
    OFFER_CREATED(Category.OFFER),
    /** Soumission d'offre refusée par les validations (motif et type d'erreur enregistrés). */
    OFFER_REJECTED(Category.OFFER),
    /** Offre appariée avec une contrepartie (avant exécution). */
    OFFER_MATCHED(Category.OFFER),
    /** Offre partiellement exécutée (quantité restante enregistrée). */
    OFFER_PARTIALLY_FILLED(Category.OFFER),
    /** Offre entièrement exécutée. */
    OFFER_FILLED(Category.OFFER),
    /** Offre annulée. */
    OFFER_CANCELLED(Category.OFFER),
    /** Offre expirée. */
    OFFER_EXPIRED(Category.OFFER),

    // ----- Transactions -----
    /** Transaction proposée par le moteur d'appariement. */
    TRANSACTION_PROPOSED(Category.TRANSACTION),
    /** Transaction acceptée (validations préalables et réservation d'énergie réussies). */
    TRANSACTION_ACCEPTED(Category.TRANSACTION),
    /** Transaction exécutée. */
    TRANSACTION_EXECUTED(Category.TRANSACTION),
    /** Transaction annulée (motif enregistré). */
    TRANSACTION_CANCELLED(Category.TRANSACTION),
    /** Transaction rejetée par le réseau (motif enregistré). */
    TRANSACTION_REJECTED_NETWORK(Category.TRANSACTION),

    // ----- Marché -----
    /** Démarrage du marché (après reconstruction de l'état). */
    MARKET_STARTED(Category.MARKET),
    /** Arrêt du marché. */
    MARKET_STOPPED(Category.MARKET),
    /** Changement de stratégie tarifaire. */
    PRICING_STRATEGY_CHANGED(Category.MARKET),
    /** Changement de configuration. */
    CONFIGURATION_CHANGED(Category.MARKET),
    /** Début d'un cycle d'appariement. */
    MATCHING_STARTED(Category.MARKET),
    /** Fin d'un cycle d'appariement (bilan). */
    MATCHING_COMPLETED(Category.MARKET),
    /** Opération refusée pour une raison métier (ex. annulation d'une offre inexistante). */
    OPERATION_REJECTED(Category.MARKET),
    /** Lignes invalides détectées et ignorées lors de la relecture du journal. */
    JOURNAL_RECOVERY(Category.MARKET);

    /** Famille d'événements, utile pour le filtrage. */
    public enum Category {
        /** Événements relatifs aux offres. */
        OFFER,
        /** Événements relatifs aux transactions. */
        TRANSACTION,
        /** Événements de fonctionnement du marché. */
        MARKET
    }

    private final Category category;

    MarketEventType(Category category) {
        this.category = category;
    }

    /** @return la famille de l'événement */
    public Category getCategory() {
        return category;
    }
}
