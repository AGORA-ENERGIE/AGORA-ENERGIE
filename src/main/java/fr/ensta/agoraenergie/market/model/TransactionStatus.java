package fr.ensta.agoraenergie.market.model;

/**
 * Statut du cycle de vie d'une transaction.
 *
 * <h2>Transitions autorisées</h2>
 * <pre>
 *  PROPOSED ──▶ ACCEPTED ──▶ EXECUTED
 *     │            │
 *     │            ├──▶ CANCELLED          (échec de règlement, erreur technique)
 *     │            └──▶ REJECTED_NETWORK   (validation finale du réseau refusée)
 *     ├──▶ CANCELLED          (contrat expiré, solde ou énergie insuffisants, offres invalides)
 *     └──▶ REJECTED_NETWORK
 * </pre>
 * <ul>
 *     <li>{@link #PROPOSED} : appariement trouvé par le moteur, prix calculé.</li>
 *     <li>{@link #ACCEPTED} : validations préalables réussies (contrats, fonds), énergie réservée.</li>
 *     <li>{@link #EXECUTED} : fonds transférés, énergie consommée, offres mises à jour.</li>
 *     <li>{@link #CANCELLED} : transaction abandonnée (motif enregistré).</li>
 *     <li>{@link #REJECTED_NETWORK} : refusée par le gestionnaire de réseau (capacité).</li>
 * </ul>
 * {@link #EXECUTED}, {@link #CANCELLED} et {@link #REJECTED_NETWORK} sont terminaux : une
 * transaction exécutée ne peut donc jamais être exécutée une seconde fois.
 */
public enum TransactionStatus {
    /** Appariement proposé. */
    PROPOSED,
    /** Validée et réservée, en attente de la validation réseau finale. */
    ACCEPTED,
    /** Exécutée (état final nominal). */
    EXECUTED,
    /** Annulée (état final). */
    CANCELLED,
    /** Rejetée par le réseau (état final). */
    REJECTED_NETWORK;

    /**
     * Indique si la transition vers {@code target} est autorisée.
     *
     * @param target statut cible
     * @return {@code true} si la transition respecte le cycle de vie documenté
     */
    public boolean canTransitionTo(TransactionStatus target) {
        if (target == null) {
            return false;
        }
        switch (this) {
            case PROPOSED:
                return target == ACCEPTED || target == CANCELLED || target == REJECTED_NETWORK;
            case ACCEPTED:
                return target == EXECUTED || target == CANCELLED || target == REJECTED_NETWORK;
            default:
                return false;
        }
    }

    /**
     * @return {@code true} si aucun changement de statut n'est plus possible
     */
    public boolean isTerminal() {
        return this == EXECUTED || this == CANCELLED || this == REJECTED_NETWORK;
    }
}
