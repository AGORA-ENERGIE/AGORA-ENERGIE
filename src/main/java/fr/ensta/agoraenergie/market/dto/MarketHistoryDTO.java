package fr.ensta.agoraenergie.market.dto;

import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;

import java.time.Instant;
import java.util.Map;

/**
 * Entrée immuable de l'historique du marché (un événement du journal), destinée à
 * l'affichage (tableau d'historique, journal d'activité, export).
 */
public final class MarketHistoryDTO {

    private final String id;
    private final long sequence;
    private final MarketEventType type;
    private final MarketEventType.Category category;
    private final Instant timestamp;
    private final String offerId;
    private final String transactionId;
    private final String participantId;
    private final MarketEvent.Outcome outcome;
    private final String reason;
    private final Map<String, String> data;

    private MarketHistoryDTO(MarketEvent e) {
        this.id = e.getId();
        this.sequence = e.getSequence();
        this.type = e.getType();
        this.category = e.getType().getCategory();
        this.timestamp = e.getTimestamp();
        this.offerId = e.getOfferId().orElse(null);
        this.transactionId = e.getTransactionId().orElse(null);
        this.participantId = e.getParticipantId().orElse(null);
        this.outcome = e.getOutcome();
        this.reason = e.getReason().orElse(null);
        this.data = e.getData();
    }

    /**
     * @param event événement du journal
     * @return le DTO correspondant
     */
    public static MarketHistoryDTO from(MarketEvent event) {
        return new MarketHistoryDTO(event);
    }

    /**
     * @return un résumé lisible d'une ligne (ex. pour une {@code ListView})
     */
    public String getSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append('#').append(sequence).append(' ').append(timestamp).append(' ').append(type);
        if (offerId != null) {
            sb.append(" offre=").append(offerId);
        }
        if (transactionId != null) {
            sb.append(" tx=").append(transactionId);
        }
        if (participantId != null) {
            sb.append(" participant=").append(participantId);
        }
        sb.append(' ').append(outcome);
        if (reason != null) {
            sb.append(" (").append(reason).append(')');
        }
        return sb.toString();
    }

    /** @return l'identifiant unique de l'événement */
    public String getId() {
        return id;
    }

    /** @return le numéro de séquence dans le journal */
    public long getSequence() {
        return sequence;
    }

    /** @return le type */
    public MarketEventType getType() {
        return type;
    }

    /** @return la famille (OFFER, TRANSACTION, MARKET) */
    public MarketEventType.Category getCategory() {
        return category;
    }

    /** @return l'horodatage */
    public Instant getTimestamp() {
        return timestamp;
    }

    /** @return l'offre concernée, ou {@code null} */
    public String getOfferId() {
        return offerId;
    }

    /** @return la transaction concernée, ou {@code null} */
    public String getTransactionId() {
        return transactionId;
    }

    /** @return le participant concerné, ou {@code null} */
    public String getParticipantId() {
        return participantId;
    }

    /** @return le résultat */
    public MarketEvent.Outcome getOutcome() {
        return outcome;
    }

    /** @return le motif d'échec, ou {@code null} */
    public String getReason() {
        return reason;
    }

    /** @return les données descriptives (non modifiables) */
    public Map<String, String> getData() {
        return data;
    }

    @Override
    public String toString() {
        return getSummary();
    }
}
