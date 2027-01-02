package fr.ensta.agoraenergie.market.dto;

import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Représentation immuable d'une transaction destinée aux couches de présentation.
 */
public final class TransactionDTO {

    private final String id;
    private final String buyOfferId;
    private final String sellOfferId;
    private final String buyerId;
    private final String sellerId;
    private final BigDecimal quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal totalAmount;
    private final BigDecimal energyLosses;
    private final TransactionStatus status;
    private final String statusReason;
    private final String pricingStrategy;
    private final String pricingDetails;
    private final Instant createdAt;
    private final Instant lastUpdatedAt;

    private TransactionDTO(Transaction t) {
        this.id = t.getId();
        this.buyOfferId = t.getBuyOfferId();
        this.sellOfferId = t.getSellOfferId();
        this.buyerId = t.getBuyerId();
        this.sellerId = t.getSellerId();
        this.quantity = t.getQuantity();
        this.unitPrice = t.getUnitPrice();
        this.totalAmount = t.getTotalAmount();
        this.energyLosses = t.getEnergyLosses();
        this.status = t.getStatus();
        this.statusReason = t.getStatusReason();
        this.pricingStrategy = t.getPricingStrategy();
        this.pricingDetails = t.getPricingDetails();
        this.createdAt = t.getCreatedAt();
        this.lastUpdatedAt = t.getLastUpdatedAt();
    }

    /**
     * @param transaction transaction du modèle
     * @return le DTO correspondant
     */
    public static TransactionDTO from(Transaction transaction) {
        return new TransactionDTO(transaction);
    }

    /** @return {@code true} si la transaction est exécutée */
    public boolean isExecuted() {
        return status == TransactionStatus.EXECUTED;
    }

    /** @return l'identifiant */
    public String getId() {
        return id;
    }

    /** @return l'offre d'achat */
    public String getBuyOfferId() {
        return buyOfferId;
    }

    /** @return l'offre de vente */
    public String getSellOfferId() {
        return sellOfferId;
    }

    /** @return l'acheteur */
    public String getBuyerId() {
        return buyerId;
    }

    /** @return le vendeur */
    public String getSellerId() {
        return sellerId;
    }

    /** @return la quantité (kWh) */
    public BigDecimal getQuantity() {
        return quantity;
    }

    /** @return le prix unitaire (EUR/kWh) */
    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    /** @return le montant total (EUR) */
    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    /** @return les pertes réseau (kWh) */
    public BigDecimal getEnergyLosses() {
        return energyLosses;
    }

    /** @return le statut */
    public TransactionStatus getStatus() {
        return status;
    }

    /** @return le motif d'annulation/rejet, ou {@code null} */
    public String getStatusReason() {
        return statusReason;
    }

    /** @return la stratégie tarifaire utilisée */
    public String getPricingStrategy() {
        return pricingStrategy;
    }

    /** @return le détail du calcul de prix */
    public String getPricingDetails() {
        return pricingDetails;
    }

    /** @return la date de création */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @return la date du dernier changement de statut */
    public Instant getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    @Override
    public String toString() {
        return id + " " + sellerId + " -> " + buyerId + " " + quantity.toPlainString() + " kWh @ "
                + unitPrice.toPlainString() + " = " + totalAmount.toPlainString() + " EUR [" + status
                + (statusReason == null ? "" : " : " + statusReason) + "]";
    }
}
