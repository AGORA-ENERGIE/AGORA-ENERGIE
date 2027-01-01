package fr.ensta.agoraenergie.market.ports;

import java.math.BigDecimal;

/**
 * Accès aux contraintes du réseau électrique (port vers le module « Réseau »,
 * par exemple {@code NetworkZone}).
 * <p>
 * Les quantités sont en kWh. Les implémentations doivent être thread-safe.
 */
public interface GridCapacityProvider {

    /**
     * @param fromParticipantId participant injectant (vendeur)
     * @param toParticipantId   participant soutirant (acheteur)
     * @return la capacité de transit actuellement disponible entre les deux participants (kWh)
     */
    BigDecimal getAvailableTransitCapacity(String fromParticipantId, String toParticipantId);

    /**
     * Indique si un transfert est techniquement possible (zones connectées, absence de
     * congestion, de maintenance, etc.).
     *
     * @param fromParticipantId vendeur
     * @param toParticipantId   acheteur
     * @param quantity          quantité à transférer (kWh)
     * @return {@code true} si le transfert est autorisé
     */
    boolean canTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity);

    /**
     * Calcule les pertes énergétiques estimées du transfert.
     *
     * @param fromParticipantId vendeur
     * @param toParticipantId   acheteur
     * @param quantity          quantité transférée (kWh)
     * @return les pertes en kWh (&ge; 0)
     */
    BigDecimal computeLosses(String fromParticipantId, String toParticipantId, BigDecimal quantity);

    /**
     * Notifie le réseau qu'un transfert a été effectivement réalisé (permet de mettre à jour
     * la capacité restante). Par défaut : aucune action.
     *
     * @param fromParticipantId vendeur
     * @param toParticipantId   acheteur
     * @param quantity          quantité transférée (kWh)
     */
    default void recordTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        // Par défaut, le réseau ne suit pas les flux réalisés.
    }
}
