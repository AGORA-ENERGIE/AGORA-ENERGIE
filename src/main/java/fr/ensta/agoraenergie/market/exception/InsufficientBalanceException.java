package fr.ensta.agoraenergie.market.exception;

import java.math.BigDecimal;

/**
 * Levée lorsqu'un acheteur ne dispose pas des fonds nécessaires pour payer une offre
 * ou une transaction (vérification à la soumission d'une offre d'achat ou au moment du débit).
 */
public class InsufficientBalanceException extends MarketException {

    private static final long serialVersionUID = 1L;

    private final String participantId;
    private final BigDecimal requiredAmount;
    private final BigDecimal availableBalance;

    /**
     * @param participantId    participant dont le solde est insuffisant
     * @param requiredAmount   montant nécessaire (en euros)
     * @param availableBalance solde disponible (en euros)
     */
    public InsufficientBalanceException(String participantId, BigDecimal requiredAmount, BigDecimal availableBalance) {
        super("Solde insuffisant pour le participant '" + participantId + "' : requis "
                + plain(requiredAmount) + " EUR, disponible " + plain(availableBalance) + " EUR");
        this.participantId = participantId;
        this.requiredAmount = requiredAmount;
        this.availableBalance = availableBalance;
    }

    private static String plain(BigDecimal value) {
        return value == null ? "?" : value.toPlainString();
    }

    /** @return le participant dont le solde est insuffisant */
    public String getParticipantId() {
        return participantId;
    }

    /** @return le montant requis */
    public BigDecimal getRequiredAmount() {
        return requiredAmount;
    }

    /** @return le solde disponible au moment de la vérification */
    public BigDecimal getAvailableBalance() {
        return availableBalance;
    }
}
