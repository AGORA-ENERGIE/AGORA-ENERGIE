package fr.ensta.agoraenergie.market.exception;

/**
 * Levée lorsqu'une offre ne respecte pas les règles du marché.
 * <p>
 * Exemples : quantité nulle ou négative, prix incohérent, date d'expiration antérieure à la
 * création, participant inconnu du marché, offre introuvable ou déjà clôturée lors d'une
 * annulation, offres incompatibles au moment de l'exécution.
 */
public class InvalidOfferException extends MarketException {

    private static final long serialVersionUID = 1L;

    private final String offerId;

    /**
     * @param message description de la règle violée
     */
    public InvalidOfferException(String message) {
        this(message, null);
    }

    /**
     * @param message description de la règle violée
     * @param offerId identifiant de l'offre concernée, ou {@code null} si l'offre n'existe pas encore
     */
    public InvalidOfferException(String message, String offerId) {
        super(message);
        this.offerId = offerId;
    }

    /**
     * @return l'identifiant de l'offre concernée, ou {@code null} s'il n'est pas applicable
     */
    public String getOfferId() {
        return offerId;
    }
}
