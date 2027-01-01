package fr.ensta.agoraenergie.market.exception;

import java.math.BigDecimal;

/**
 * Levée lorsqu'un vendeur ne dispose pas de l'énergie nécessaire (production ou stockage)
 * pour honorer une offre de vente ou une réservation d'énergie.
 * <p>
 * Cette exception complète les quatre exceptions du cahier des charges : sans elle, un manque
 * d'énergie ne pourrait pas être distingué d'une offre invalide par le module appelant.
 */
public class InsufficientEnergyException extends MarketException {

    private static final long serialVersionUID = 1L;

    private final String participantId;
    private final BigDecimal requestedQuantity;
    private final BigDecimal availableQuantity;

    /**
     * @param participantId     participant vendeur
     * @param requestedQuantity quantité demandée (kWh)
     * @param availableQuantity quantité disponible (kWh)
     */
    public InsufficientEnergyException(String participantId, BigDecimal requestedQuantity, BigDecimal availableQuantity) {
        super("Energie insuffisante pour le participant '" + participantId + "' : demande "
                + plain(requestedQuantity) + " kWh, disponible " + plain(availableQuantity) + " kWh");
        this.participantId = participantId;
        this.requestedQuantity = requestedQuantity;
        this.availableQuantity = availableQuantity;
    }

    private static String plain(BigDecimal value) {
        return value == null ? "?" : value.toPlainString();
    }

    /** @return le participant vendeur */
    public String getParticipantId() {
        return participantId;
    }

    /** @return la quantité demandée */
    public BigDecimal getRequestedQuantity() {
        return requestedQuantity;
    }

    /** @return la quantité disponible au moment de la demande */
    public BigDecimal getAvailableQuantity() {
        return availableQuantity;
    }
}
