package fr.ensta.agoraenergie.market.exception;

/**
 * Classe mère de toutes les exceptions métier du marché de l'énergie.
 * <p>
 * Il s'agit d'une exception <em>vérifiée</em> : le module appelant (autre module métier,
 * façade {@code MarketService}, future interface JavaFX) est obligé de traiter explicitement
 * les refus métier. Chaque sous-classe identifie une cause précise de refus, ce qui permet au
 * code appelant de réagir de manière ciblée (afficher un message, proposer une correction...).
 */
public abstract class MarketException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * @param message description lisible de l'erreur métier
     */
    protected MarketException(String message) {
        super(message);
    }

    /**
     * @param message description lisible de l'erreur métier
     * @param cause   cause d'origine
     */
    protected MarketException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * Retourne un code stable identifiant le type d'erreur. Ce code est enregistré
     * dans le journal {@code market-history.jsonl} (champ {@code errorType}).
     *
     * @return le nom simple de la classe d'exception (ex. {@code InsufficientBalanceException})
     */
    public String getErrorCode() {
        return getClass().getSimpleName();
    }
}
