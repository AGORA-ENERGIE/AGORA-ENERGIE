package fr.ensta.agoraenergie.market.exception;

/**
 * Erreur technique d'accès aux fichiers de persistance du marché (lecture ou écriture
 * de {@code market-history.jsonl} / {@code market-config.json}).
 * <p>
 * Il s'agit d'une exception non vérifiée car elle ne correspond pas à un refus métier mais
 * à un problème d'infrastructure (disque plein, droits insuffisants, fichier corrompu...).
 * Elle n'est jamais masquée : elle remonte jusqu'au module appelant.
 */
public class MarketPersistenceException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message description de l'erreur
     * @param cause   cause d'origine (généralement une {@link java.io.IOException})
     */
    public MarketPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * @param message description de l'erreur
     */
    public MarketPersistenceException(String message) {
        super(message);
    }
}
