package fr.ensta.agoraenergie.market.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Offre d'achat ou de vente d'énergie déposée sur le marché.
 * <p>
 * Les quantités sont exprimées en kWh (précision 1 Wh, soit {@value #QUANTITY_SCALE} décimales)
 * et les prix en euros par kWh ({@value #PRICE_SCALE} décimales). Les attributs d'identité
 * (identifiant, participant, type, prix, dates) sont immuables ; seuls la quantité restante,
 * le statut et la date de dernière mise à jour évoluent, exclusivement via les méthodes
 * {@link #fill(BigDecimal, Instant)}, {@link #cancel(Instant)} et {@link #expire(Instant)}
 * qui garantissent les invariants du cycle de vie (voir {@link OfferStatus}).
 * <p>
 * Le marché n'expose jamais ses instances internes : les méthodes de consultation retournent
 * des copies ({@link #copy()}). Cette classe n'est pas thread-safe ; la synchronisation est
 * assurée par {@code EnergyMarket}.
 */
public final class Offer {

    /** Nombre de décimales des quantités (kWh). */
    public static final int QUANTITY_SCALE = 3;
    /** Nombre de décimales des prix (EUR/kWh). */
    public static final int PRICE_SCALE = 4;

    private final String id;
    private final String participantId;
    private final OfferType type;
    private final BigDecimal initialQuantity;
    private final BigDecimal limitPrice;
    private final Instant createdAt;
    private final Instant expiresAt;
    private final long sequence;
    private BigDecimal remainingQuantity;
    private OfferStatus status;
    private Instant lastUpdatedAt;

    private Offer(String id, String participantId, OfferType type, BigDecimal initialQuantity,
                  BigDecimal remainingQuantity, BigDecimal limitPrice, Instant createdAt, Instant expiresAt,
                  long sequence, OfferStatus status, Instant lastUpdatedAt) {
        this.id = requireText(id, "id");
        this.participantId = requireText(participantId, "participantId");
        this.type = Objects.requireNonNull(type, "type");
        this.initialQuantity = scaleQuantity(initialQuantity);
        this.remainingQuantity = scaleQuantity(remainingQuantity);
        this.limitPrice = scalePrice(limitPrice);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.status = Objects.requireNonNull(status, "status");
        this.lastUpdatedAt = lastUpdatedAt == null ? createdAt : lastUpdatedAt;
        this.sequence = sequence;
        if (this.initialQuantity.signum() <= 0) {
            throw new IllegalArgumentException("La quantité initiale doit être strictement positive");
        }
        if (this.remainingQuantity.signum() < 0 || this.remainingQuantity.compareTo(this.initialQuantity) > 0) {
            throw new IllegalArgumentException("Quantité restante incohérente : " + this.remainingQuantity);
        }
        if (this.limitPrice.signum() <= 0) {
            throw new IllegalArgumentException("Le prix limite doit être strictement positif");
        }
        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("La date d'expiration doit être postérieure à la création");
        }
        if (status == OfferStatus.FILLED && this.remainingQuantity.signum() != 0) {
            throw new IllegalArgumentException("Une offre FILLED doit avoir une quantité restante nulle");
        }
        if (status.isOpen() && this.remainingQuantity.signum() == 0) {
            throw new IllegalArgumentException("Une offre ouverte doit avoir une quantité restante positive");
        }
    }

    /**
     * Crée une nouvelle offre au statut {@link OfferStatus#ACTIVE} avec un identifiant unique.
     * Les règles métier (prix maximum, participant connu...) sont vérifiées en amont par
     * {@code MarketValidator} ; ce constructeur ne garantit que les invariants structurels.
     *
     * @param participantId identifiant du participant émetteur
     * @param type          achat ou vente
     * @param quantity      quantité proposée en kWh (strictement positive, 3 décimales max)
     * @param limitPrice    prix limite en EUR/kWh (strictement positif, 4 décimales max)
     * @param createdAt     date de création
     * @param expiresAt     date d'expiration (strictement postérieure à la création)
     * @param sequence      numéro d'ordre d'arrivée, utilisé pour la priorité FIFO
     * @return la nouvelle offre
     * @throws IllegalArgumentException si un invariant structurel est violé
     */
    public static Offer create(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice,
                               Instant createdAt, Instant expiresAt, long sequence) {
        return new Offer("OFF-" + UUID.randomUUID(), participantId, type, quantity, quantity, limitPrice,
                createdAt, expiresAt, sequence, OfferStatus.ACTIVE, createdAt);
    }

    /**
     * Reconstruit une offre à partir de son état persisté (relecture du journal).
     *
     * @param id                identifiant d'origine
     * @param participantId     participant émetteur
     * @param type              achat ou vente
     * @param initialQuantity   quantité initiale
     * @param remainingQuantity quantité restante
     * @param limitPrice        prix limite
     * @param createdAt         date de création
     * @param expiresAt         date d'expiration
     * @param sequence          numéro d'ordre d'arrivée
     * @param status            statut
     * @param lastUpdatedAt     date de dernière mise à jour
     * @return l'offre reconstruite
     * @throws IllegalArgumentException si l'état est incohérent
     */
    public static Offer restore(String id, String participantId, OfferType type, BigDecimal initialQuantity,
                                BigDecimal remainingQuantity, BigDecimal limitPrice, Instant createdAt,
                                Instant expiresAt, long sequence, OfferStatus status, Instant lastUpdatedAt) {
        return new Offer(id, participantId, type, initialQuantity, remainingQuantity, limitPrice, createdAt,
                expiresAt, sequence, status, lastUpdatedAt);
    }

    /**
     * @return une copie indépendante de l'offre (instantané)
     */
    public Offer copy() {
        return new Offer(id, participantId, type, initialQuantity, remainingQuantity, limitPrice, createdAt,
                expiresAt, sequence, status, lastUpdatedAt);
    }

    /**
     * Enregistre l'exécution d'une partie (ou de la totalité) de la quantité restante.
     *
     * @param quantity quantité exécutée (0 &lt; quantity &le; quantité restante)
     * @param at       date de l'exécution
     * @throws IllegalStateException    si l'offre n'est plus ouverte
     * @throws IllegalArgumentException si la quantité est invalide
     */
    public void fill(BigDecimal quantity, Instant at) {
        requireOpen("exécuter");
        BigDecimal q = scaleQuantity(quantity);
        if (q.signum() <= 0 || q.compareTo(remainingQuantity) > 0) {
            throw new IllegalArgumentException("Quantité exécutée invalide " + q.toPlainString()
                    + " (restant : " + remainingQuantity.toPlainString() + ")");
        }
        remainingQuantity = remainingQuantity.subtract(q);
        status = remainingQuantity.signum() == 0 ? OfferStatus.FILLED : OfferStatus.PARTIALLY_FILLED;
        lastUpdatedAt = Objects.requireNonNull(at, "at");
    }

    /**
     * Annule l'offre. La quantité restante est conservée pour l'historique.
     *
     * @param at date d'annulation
     * @throws IllegalStateException si l'offre n'est plus ouverte
     */
    public void cancel(Instant at) {
        requireOpen("annuler");
        status = OfferStatus.CANCELLED;
        lastUpdatedAt = Objects.requireNonNull(at, "at");
    }

    /**
     * Marque l'offre comme expirée.
     *
     * @param at date de constat de l'expiration
     * @throws IllegalStateException si l'offre n'est plus ouverte
     */
    public void expire(Instant at) {
        requireOpen("expirer");
        status = OfferStatus.EXPIRED;
        lastUpdatedAt = Objects.requireNonNull(at, "at");
    }

    private void requireOpen(String action) {
        if (!status.isOpen()) {
            throw new IllegalStateException("Impossible d'" + action + " l'offre " + id + " au statut " + status);
        }
    }

    /**
     * @param at instant de référence
     * @return {@code true} si la date d'expiration est atteinte ou dépassée à {@code at}
     */
    public boolean isExpiredAt(Instant at) {
        return !at.isBefore(expiresAt);
    }

    /**
     * @param at instant de référence
     * @return {@code true} si l'offre est ouverte et non expirée, donc appariable
     */
    public boolean isTradableAt(Instant at) {
        return status.isOpen() && !isExpiredAt(at);
    }

    /** @return {@code true} si l'offre est encore dans le carnet d'ordres */
    public boolean isOpen() {
        return status.isOpen();
    }

    /** @return {@code true} pour une offre d'achat */
    public boolean isBuy() {
        return type == OfferType.BUY;
    }

    /** @return {@code true} pour une offre de vente */
    public boolean isSell() {
        return type == OfferType.SELL;
    }

    /** @return la quantité déjà exécutée */
    public BigDecimal getFilledQuantity() {
        return initialQuantity.subtract(remainingQuantity);
    }

    /** @return l'identifiant unique de l'offre */
    public String getId() {
        return id;
    }

    /** @return l'identifiant du participant émetteur */
    public String getParticipantId() {
        return participantId;
    }

    /** @return le sens de l'offre */
    public OfferType getType() {
        return type;
    }

    /** @return la quantité initialement proposée (kWh) */
    public BigDecimal getInitialQuantity() {
        return initialQuantity;
    }

    /** @return la quantité restant à exécuter (kWh) */
    public BigDecimal getRemainingQuantity() {
        return remainingQuantity;
    }

    /** @return le prix limite (maximum pour un achat, minimum pour une vente) en EUR/kWh */
    public BigDecimal getLimitPrice() {
        return limitPrice;
    }

    /** @return la date de création */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @return la date d'expiration */
    public Instant getExpiresAt() {
        return expiresAt;
    }

    /** @return le numéro d'ordre d'arrivée (priorité FIFO) */
    public long getSequence() {
        return sequence;
    }

    /** @return le statut courant */
    public OfferStatus getStatus() {
        return status;
    }

    /** @return la date de dernière modification d'état */
    public Instant getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    /**
     * Normalise une quantité à {@value #QUANTITY_SCALE} décimales sans arrondi.
     *
     * @param quantity quantité
     * @return la quantité normalisée
     * @throws IllegalArgumentException si la valeur est nulle ou trop précise
     */
    public static BigDecimal scaleQuantity(BigDecimal quantity) {
        return scale(quantity, QUANTITY_SCALE, "quantité");
    }

    /**
     * Normalise un prix à {@value #PRICE_SCALE} décimales sans arrondi.
     *
     * @param price prix
     * @return le prix normalisé
     * @throws IllegalArgumentException si la valeur est nulle ou trop précise
     */
    public static BigDecimal scalePrice(BigDecimal price) {
        return scale(price, PRICE_SCALE, "prix");
    }

    private static BigDecimal scale(BigDecimal value, int scale, String label) {
        Objects.requireNonNull(value, label);
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Précision maximale dépassée pour " + label + " : "
                    + value.toPlainString() + " (" + scale + " décimales max)", e);
        }
    }

    private static String requireText(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " ne doit pas être vide");
        }
        return value;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Offer)) {
            return false;
        }
        return id.equals(((Offer) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Offer{" + id + ", " + type + ", participant=" + participantId + ", remaining="
                + remainingQuantity.toPlainString() + "/" + initialQuantity.toPlainString() + " kWh, price="
                + limitPrice.toPlainString() + ", status=" + status + '}';
    }
}
