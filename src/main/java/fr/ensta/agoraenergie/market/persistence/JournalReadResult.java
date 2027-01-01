package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.model.MarketEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Résultat immuable de la lecture du journal : événements valides (dans l'ordre du fichier)
 * et lignes invalides détectées (JSON corrompu, ligne partiellement écrite...).
 */
public final class JournalReadResult {

    private final List<MarketEvent> events;
    private final List<InvalidLine> invalidLines;

    /**
     * @param events       événements valides
     * @param invalidLines lignes invalides
     */
    public JournalReadResult(List<MarketEvent> events, List<InvalidLine> invalidLines) {
        this.events = Collections.unmodifiableList(new ArrayList<>(events));
        this.invalidLines = Collections.unmodifiableList(new ArrayList<>(invalidLines));
    }

    /** @return les événements valides (non modifiables) */
    public List<MarketEvent> getEvents() {
        return events;
    }

    /** @return les lignes invalides ignorées (non modifiables) */
    public List<InvalidLine> getInvalidLines() {
        return invalidLines;
    }

    /** @return {@code true} si aucune ligne invalide n'a été détectée */
    public boolean isClean() {
        return invalidLines.isEmpty();
    }

    /**
     * Ligne du journal qui n'a pas pu être décodée. Elle reste intacte dans le fichier
     * (aucune donnée n'est supprimée) mais est ignorée lors de la reconstruction.
     */
    public static final class InvalidLine {
        private final int lineNumber;
        private final String content;
        private final String error;
        private final boolean truncated;

        /**
         * @param lineNumber numéro de ligne (à partir de 1)
         * @param content    contenu (éventuellement abrégé)
         * @param error      description de l'erreur
         * @param truncated  {@code true} s'il s'agit d'une dernière ligne sans fin de ligne (écriture interrompue)
         */
        public InvalidLine(int lineNumber, String content, String error, boolean truncated) {
            this.lineNumber = lineNumber;
            this.content = content;
            this.error = error;
            this.truncated = truncated;
        }

        /** @return le numéro de ligne */
        public int getLineNumber() {
            return lineNumber;
        }

        /** @return le contenu (abrégé à 200 caractères) */
        public String getContent() {
            return content;
        }

        /** @return la description de l'erreur */
        public String getError() {
            return error;
        }

        /** @return {@code true} si la ligne semble résulter d'une écriture interrompue */
        public boolean isTruncated() {
            return truncated;
        }

        @Override
        public String toString() {
            return "ligne " + lineNumber + (truncated ? " (tronquée)" : "") + " : " + error;
        }
    }
}
