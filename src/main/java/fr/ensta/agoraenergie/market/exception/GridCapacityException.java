package fr.ensta.agoraenergie.market.exception;

import java.math.BigDecimal;

/**
 * Levée lorsque le réseau ne peut pas acheminer l'énergie d'un vendeur vers un acheteur
 * (capacité de transit insuffisante ou transfert interdit entre les deux participants).
 * <p>
 * Une transaction refusée pour cette raison passe au statut
 * {@code TransactionStatus.REJECTED_NETWORK}.
 */
public class GridCapacityException extends MarketException {

    private static final long serialVersionUID = 1L;

    private final String fromParticipantId;
    private final String toParticipantId;
    private final BigDecimal requestedQuantity;
    private final BigDecimal availableCapacity;

    /**
     * @param fromParticipantId participant injectant l'énergie (vendeur)
     * @param toParticipantId   participant soutirant l'énergie (acheteur)
     * @param requestedQuantity quantité demandée (kWh)
     * @param availableCapacity capacité disponible (kWh), éventuellement {@code null} si inconnue
     * @param message           explication détaillée
     */
    public GridCapacityException(String fromParticipantId, String toParticipantId,
                                 BigDecimal requestedQuantity, BigDecimal availableCapacity, String message) {
        super(message);
        this.fromParticipantId = fromParticipantId;
        this.toParticipantId = toParticipantId;
        this.requestedQuantity = requestedQuantity;
        this.availableCapacity = availableCapacity;
    }

    /** @return le participant source (vendeur) */
    public String getFromParticipantId() {
        return fromParticipantId;
    }

    /** @return le participant destination (acheteur) */
    public String getToParticipantId() {
        return toParticipantId;
    }

    /** @return la quantité dont le transit a été demandé */
    public BigDecimal getRequestedQuantity() {
        return requestedQuantity;
    }

    /** @return la capacité disponible signalée par le réseau, ou {@code null} */
    public BigDecimal getAvailableCapacity() {
        return availableCapacity;
    }
}
