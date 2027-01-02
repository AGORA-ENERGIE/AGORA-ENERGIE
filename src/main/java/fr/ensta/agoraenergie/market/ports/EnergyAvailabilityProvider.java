package fr.ensta.agoraenergie.market.ports;

import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;

import java.math.BigDecimal;

/**
 * Accès à l'énergie disponible des vendeurs (port vers le module « Équipements » :
 * production, stockage, batteries, V2G...).
 * <p>
 * Protocole de réservation en deux phases utilisé par {@code TransactionExecutor} :
 * <ol>
 *     <li>{@link #reserveEnergy} bloque la quantité (elle n'est plus disponible pour une autre vente) ;</li>
 *     <li>{@link #confirmReservation} consomme définitivement l'énergie réservée (transaction exécutée) ;</li>
 *     <li>ou {@link #releaseReservation} la rend disponible (échec de la transaction).</li>
 * </ol>
 * Les quantités sont en kWh. Les implémentations doivent être thread-safe.
 */
public interface EnergyAvailabilityProvider {

    /**
     * @param participantId participant vendeur
     * @return l'énergie disponible (non réservée) en kWh, jamais {@code null}
     */
    BigDecimal getAvailableEnergy(String participantId);

    /**
     * Réserve une quantité d'énergie.
     *
     * @param participantId participant vendeur
     * @param quantity      quantité strictement positive (kWh)
     * @return l'identifiant de la réservation
     * @throws InsufficientEnergyException si l'énergie disponible est insuffisante
     */
    String reserveEnergy(String participantId, BigDecimal quantity) throws InsufficientEnergyException;

    /**
     * Confirme une réservation : l'énergie est consommée (livrée à l'acheteur).
     *
     * @param reservationId identifiant retourné par {@link #reserveEnergy}
     * @throws IllegalArgumentException si la réservation est inconnue
     */
    void confirmReservation(String reservationId);

    /**
     * Libère une réservation : l'énergie redevient disponible.
     *
     * @param reservationId identifiant retourné par {@link #reserveEnergy}
     * @throws IllegalArgumentException si la réservation est inconnue
     */
    void releaseReservation(String reservationId);
}
