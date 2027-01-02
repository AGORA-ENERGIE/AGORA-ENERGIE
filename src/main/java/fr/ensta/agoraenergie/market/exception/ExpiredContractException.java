package fr.ensta.agoraenergie.market.exception;

/**
 * Levée lorsqu'un participant ne dispose pas d'un contrat valide (expiré, absent ou ne
 * l'autorisant pas à échanger sur le marché local) au moment d'une opération de marché.
 */
public class ExpiredContractException extends MarketException {

    private static final long serialVersionUID = 1L;

    private final String participantId;

    /**
     * @param participantId participant dont le contrat n'est pas valide
     * @param message       explication détaillée
     */
    public ExpiredContractException(String participantId, String message) {
        super(message);
        this.participantId = participantId;
    }

    /** @return le participant dont le contrat est invalide */
    public String getParticipantId() {
        return participantId;
    }
}
