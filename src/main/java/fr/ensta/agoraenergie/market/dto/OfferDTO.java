package fr.ensta.agoraenergie.market.dto;

import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Représentation immuable d'une offre destinée aux couches de présentation (tableaux JavaFX,
 * CLI, rapports). Indépendant de JavaFX ; utilisable directement avec
 * {@code PropertyValueFactory} grâce aux accesseurs {@code getXxx()}.
 */
public final class OfferDTO {

    private final String id;
    private final String participantId;
    private final OfferType type;
    private final OfferStatus status;
    private final BigDecimal initialQuantity;
    private final BigDecimal remainingQuantity;
    private final BigDecimal filledQuantity;
    private final BigDecimal limitPrice;
    private final Instant createdAt;
    private final Instant expiresAt;
    private final Instant lastUpdatedAt;
    private final long sequence;

    private OfferDTO(Offer offer) {
        this.id = offer.getId();
        this.participantId = offer.getParticipantId();
        this.type = offer.getType();
        this.status = offer.getStatus();
        this.initialQuantity = offer.getInitialQuantity();
        this.remainingQuantity = offer.getRemainingQuantity();
        this.filledQuantity = offer.getFilledQuantity();
        this.limitPrice = offer.getLimitPrice();
        this.createdAt = offer.getCreatedAt();
        this.expiresAt = offer.getExpiresAt();
        this.lastUpdatedAt = offer.getLastUpdatedAt();
        this.sequence = offer.getSequence();
    }

    /**
     * @param offer offre du modèle
     * @return le DTO correspondant
     */
    public static OfferDTO from(Offer offer) {
        return new OfferDTO(offer);
    }

    /** @return {@code true} si l'offre est encore dans le carnet */
    public boolean isActive() {
        return status.isOpen();
    }

    /** @return le taux d'exécution en pourcentage (0 à 100, 1 décimale) */
    public BigDecimal getFillRatePercent() {
        return filledQuantity.multiply(BigDecimal.valueOf(100)).divide(initialQuantity, 1, RoundingMode.HALF_UP);
    }

    /** @return l'identifiant */
    public String getId() {
        return id;
    }

    /** @return le participant émetteur */
    public String getParticipantId() {
        return participantId;
    }

    /** @return le type (BUY/SELL) */
    public OfferType getType() {
        return type;
    }

    /** @return le statut */
    public OfferStatus getStatus() {
        return status;
    }

    /** @return la quantité initiale (kWh) */
    public BigDecimal getInitialQuantity() {
        return initialQuantity;
    }

    /** @return la quantité restante (kWh) */
    public BigDecimal getRemainingQuantity() {
        return remainingQuantity;
    }

    /** @return la quantité exécutée (kWh) */
    public BigDecimal getFilledQuantity() {
        return filledQuantity;
    }

    /** @return le prix limite (EUR/kWh) */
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

    /** @return la date de dernière mise à jour */
    public Instant getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    /** @return le numéro d'ordre d'arrivée */
    public long getSequence() {
        return sequence;
    }

    @Override
    public String toString() {
        return type + " " + id + " [" + participantId + "] " + remainingQuantity.toPlainString() + "/"
                + initialQuantity.toPlainString() + " kWh @ " + limitPrice.toPlainString() + " EUR/kWh - " + status;
    }
}
