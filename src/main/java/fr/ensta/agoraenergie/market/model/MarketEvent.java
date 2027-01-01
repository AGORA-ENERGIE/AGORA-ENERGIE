package fr.ensta.agoraenergie.market.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Événement immuable du journal du marché (une ligne de {@code market-history.jsonl}).
 * <p>
 * Chaque événement possède un identifiant unique, un numéro de séquence (attribué par le
 * dépôt lors de l'écriture), un type, un horodatage, des références optionnelles vers une
 * offre, une transaction et un participant, un résultat, un motif d'échec éventuel et un
 * dictionnaire de données textuelles décrivant l'événement. Les données contiennent un
 * instantané complet de l'offre ou de la transaction concernée, ce qui permet de reconstruire
 * l'état du marché par simple relecture.
 */
public final class MarketEvent {

    /** Résultat de l'opération décrite par l'événement. */
    public enum Outcome {
        /** Opération réussie. */
        SUCCESS,
        /** Opération refusée ou en échec (voir le motif). */
        FAILURE,
        /** Événement purement informatif. */
        INFO
    }

    private final String id;
    private final long sequence;
    private final MarketEventType type;
    private final Instant timestamp;
    private final String offerId;
    private final String transactionId;
    private final String participantId;
    private final Outcome outcome;
    private final String reason;
    private final Map<String, String> data;

    private MarketEvent(Builder b) {
        this.id = b.id == null ? "EVT-" + UUID.randomUUID() : b.id;
        this.sequence = b.sequence;
        this.type = Objects.requireNonNull(b.type, "type");
        this.timestamp = Objects.requireNonNull(b.timestamp, "timestamp");
        this.offerId = b.offerId;
        this.transactionId = b.transactionId;
        this.participantId = b.participantId;
        this.outcome = b.outcome == null ? Outcome.INFO : b.outcome;
        this.reason = b.reason;
        this.data = Collections.unmodifiableMap(new LinkedHashMap<>(b.data));
    }

    /**
     * @param type      type d'événement
     * @param timestamp horodatage
     * @return un constructeur d'événement
     */
    public static Builder builder(MarketEventType type, Instant timestamp) {
        return new Builder(type, timestamp);
    }

    /**
     * Retourne une copie de l'événement portant le numéro de séquence indiqué.
     *
     * @param newSequence numéro de séquence attribué par le dépôt
     * @return la copie numérotée
     */
    public MarketEvent withSequence(long newSequence) {
        return toBuilder().sequence(newSequence).build();
    }

    /** @return un constructeur pré-rempli avec les valeurs de cet événement */
    public Builder toBuilder() {
        Builder b = new Builder(type, timestamp);
        b.id = id;
        b.sequence = sequence;
        b.offerId = offerId;
        b.transactionId = transactionId;
        b.participantId = participantId;
        b.outcome = outcome;
        b.reason = reason;
        b.data.putAll(data);
        return b;
    }

    /**
     * @param participant identifiant de participant
     * @return {@code true} si l'événement concerne ce participant (émetteur, acheteur ou vendeur)
     */
    public boolean concernsParticipant(String participant) {
        return participant != null && (participant.equals(participantId)
                || participant.equals(data.get(MarketEvents.BUYER_ID))
                || participant.equals(data.get(MarketEvents.SELLER_ID)));
    }

    /** @return l'identifiant unique */
    public String getId() {
        return id;
    }

    /** @return le numéro de séquence (ordre d'écriture dans le journal), 0 si non encore écrit */
    public long getSequence() {
        return sequence;
    }

    /** @return le type */
    public MarketEventType getType() {
        return type;
    }

    /** @return l'horodatage */
    public Instant getTimestamp() {
        return timestamp;
    }

    /** @return l'offre concernée */
    public Optional<String> getOfferId() {
        return Optional.ofNullable(offerId);
    }

    /** @return la transaction concernée */
    public Optional<String> getTransactionId() {
        return Optional.ofNullable(transactionId);
    }

    /** @return le participant concerné */
    public Optional<String> getParticipantId() {
        return Optional.ofNullable(participantId);
    }

    /** @return le résultat */
    public Outcome getOutcome() {
        return outcome;
    }

    /** @return le motif d'échec ou d'annulation */
    public Optional<String> getReason() {
        return Optional.ofNullable(reason);
    }

    /** @return les données descriptives (non modifiables) */
    public Map<String, String> getData() {
        return data;
    }

    @Override
    public String toString() {
        return "MarketEvent{#" + sequence + " " + type + " @" + timestamp
                + (offerId == null ? "" : " offer=" + offerId)
                + (transactionId == null ? "" : " tx=" + transactionId)
                + (participantId == null ? "" : " participant=" + participantId)
                + " " + outcome + (reason == null ? "" : " reason=" + reason) + '}';
    }

    /**
     * Constructeur fluide d'événements.
     */
    public static final class Builder {
        private String id;
        private long sequence;
        private final MarketEventType type;
        private final Instant timestamp;
        private String offerId;
        private String transactionId;
        private String participantId;
        private Outcome outcome;
        private String reason;
        private final Map<String, String> data = new LinkedHashMap<>();

        private Builder(MarketEventType type, Instant timestamp) {
            this.type = type;
            this.timestamp = timestamp;
        }

        /**
         * @param value identifiant à conserver (relecture du journal)
         * @return ce constructeur
         */
        public Builder id(String value) {
            this.id = value;
            return this;
        }

        /**
         * @param value numéro de séquence
         * @return ce constructeur
         */
        public Builder sequence(long value) {
            this.sequence = value;
            return this;
        }

        /**
         * @param value offre concernée
         * @return ce constructeur
         */
        public Builder offerId(String value) {
            this.offerId = value;
            return this;
        }

        /**
         * @param value transaction concernée
         * @return ce constructeur
         */
        public Builder transactionId(String value) {
            this.transactionId = value;
            return this;
        }

        /**
         * @param value participant concerné
         * @return ce constructeur
         */
        public Builder participantId(String value) {
            this.participantId = value;
            return this;
        }

        /**
         * @param value résultat
         * @return ce constructeur
         */
        public Builder outcome(Outcome value) {
            this.outcome = value;
            return this;
        }

        /**
         * @param value motif d'échec
         * @return ce constructeur
         */
        public Builder reason(String value) {
            this.reason = value;
            return this;
        }

        /**
         * Ajoute une donnée descriptive (ignorée si la valeur est {@code null}).
         *
         * @param key   clé
         * @param value valeur (convertie en texte)
         * @return ce constructeur
         */
        public Builder put(String key, Object value) {
            if (key != null && value != null) {
                data.put(key, value instanceof java.math.BigDecimal
                        ? ((java.math.BigDecimal) value).toPlainString() : String.valueOf(value));
            }
            return this;
        }

        /**
         * @param values données à ajouter
         * @return ce constructeur
         */
        public Builder putAll(Map<String, String> values) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                put(e.getKey(), e.getValue());
            }
            return this;
        }

        /** @return l'événement construit */
        public MarketEvent build() {
            return new MarketEvent(this);
        }
    }
}
