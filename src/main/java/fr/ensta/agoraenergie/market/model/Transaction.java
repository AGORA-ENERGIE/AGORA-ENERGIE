package fr.ensta.agoraenergie.market.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Échange d'énergie entre un acheteur et un vendeur, issu de l'appariement de deux offres.
 * <p>
 * Montant total = quantité × prix unitaire, arrondi au centime ({@link RoundingMode#HALF_UP}).
 * Les pertes réseau éventuelles sont informatives : par hypothèse, le règlement financier
 * porte sur la quantité injectée par le vendeur (voir documentation du module).
 * <p>
 * Le statut évolue uniquement via {@link #accept(Instant)}, {@link #execute(Instant, BigDecimal)},
 * {@link #cancel(Instant, String)} et {@link #rejectByNetwork(Instant, String)} qui appliquent les
 * transitions documentées dans {@link TransactionStatus}. Cette classe n'est pas thread-safe ;
 * la synchronisation est assurée par {@code TransactionExecutor}.
 */
public final class Transaction {

    /** Nombre de décimales des montants (centimes d'euro). */
    public static final int AMOUNT_SCALE = 2;

    private final String id;
    private final String buyOfferId;
    private final String sellOfferId;
    private final String buyerId;
    private final String sellerId;
    private final BigDecimal quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal totalAmount;
    private final Instant createdAt;
    private final String pricingStrategy;
    private final String pricingDetails;
    private TransactionStatus status;
    private Instant lastUpdatedAt;
    private String statusReason;
    private BigDecimal energyLosses;

    private Transaction(String id, String buyOfferId, String sellOfferId, String buyerId, String sellerId,
                        BigDecimal quantity, BigDecimal unitPrice, Instant createdAt, String pricingStrategy,
                        String pricingDetails, TransactionStatus status, Instant lastUpdatedAt,
                        String statusReason, BigDecimal energyLosses) {
        this.id = Objects.requireNonNull(id, "id");
        this.buyOfferId = Objects.requireNonNull(buyOfferId, "buyOfferId");
        this.sellOfferId = Objects.requireNonNull(sellOfferId, "sellOfferId");
        this.buyerId = Objects.requireNonNull(buyerId, "buyerId");
        this.sellerId = Objects.requireNonNull(sellerId, "sellerId");
        this.quantity = Offer.scaleQuantity(quantity);
        this.unitPrice = Offer.scalePrice(unitPrice);
        if (this.quantity.signum() <= 0 || this.unitPrice.signum() <= 0) {
            throw new IllegalArgumentException("Quantité et prix d'une transaction doivent être positifs");
        }
        this.totalAmount = computeAmount(this.quantity, this.unitPrice);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.pricingStrategy = pricingStrategy == null ? "UNKNOWN" : pricingStrategy;
        this.pricingDetails = pricingDetails == null ? "" : pricingDetails;
        this.status = Objects.requireNonNull(status, "status");
        this.lastUpdatedAt = lastUpdatedAt == null ? createdAt : lastUpdatedAt;
        this.statusReason = statusReason;
        this.energyLosses = energyLosses == null ? BigDecimal.ZERO.setScale(Offer.QUANTITY_SCALE) : energyLosses;
    }

    /**
     * Crée une transaction au statut {@link TransactionStatus#PROPOSED}.
     *
     * @param buyOffer        offre d'achat appariée
     * @param sellOffer       offre de vente appariée
     * @param quantity        quantité échangée (kWh)
     * @param unitPrice       prix unitaire retenu (EUR/kWh)
     * @param pricingStrategy nom de la stratégie tarifaire utilisée
     * @param pricingDetails  explication du calcul du prix
     * @param at              date de création
     * @return la transaction proposée
     */
    public static Transaction propose(Offer buyOffer, Offer sellOffer, BigDecimal quantity, BigDecimal unitPrice,
                                      String pricingStrategy, String pricingDetails, Instant at) {
        return new Transaction("TX-" + UUID.randomUUID(), buyOffer.getId(), sellOffer.getId(),
                buyOffer.getParticipantId(), sellOffer.getParticipantId(), quantity, unitPrice, at,
                pricingStrategy, pricingDetails, TransactionStatus.PROPOSED, at, null, null);
    }

    /**
     * Reconstruit une transaction depuis son état persisté.
     *
     * @param id              identifiant
     * @param buyOfferId      offre d'achat
     * @param sellOfferId     offre de vente
     * @param buyerId         acheteur
     * @param sellerId        vendeur
     * @param quantity        quantité
     * @param unitPrice       prix unitaire
     * @param createdAt       date de création
     * @param pricingStrategy stratégie tarifaire
     * @param pricingDetails  détail du calcul
     * @param status          statut
     * @param lastUpdatedAt   date de dernière mise à jour
     * @param statusReason    motif (annulation/rejet), peut être {@code null}
     * @param energyLosses    pertes réseau (kWh), peut être {@code null}
     * @return la transaction reconstruite
     */
    public static Transaction restore(String id, String buyOfferId, String sellOfferId, String buyerId,
                                      String sellerId, BigDecimal quantity, BigDecimal unitPrice, Instant createdAt,
                                      String pricingStrategy, String pricingDetails, TransactionStatus status,
                                      Instant lastUpdatedAt, String statusReason, BigDecimal energyLosses) {
        return new Transaction(id, buyOfferId, sellOfferId, buyerId, sellerId, quantity, unitPrice, createdAt,
                pricingStrategy, pricingDetails, status, lastUpdatedAt, statusReason, energyLosses);
    }

    /**
     * Calcule un montant monétaire : quantité × prix, arrondi au centime.
     *
     * @param quantity  quantité en kWh
     * @param unitPrice prix en EUR/kWh
     * @return le montant en euros (2 décimales)
     */
    public static BigDecimal computeAmount(BigDecimal quantity, BigDecimal unitPrice) {
        return quantity.multiply(unitPrice).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    /** @return une copie indépendante (instantané) */
    public Transaction copy() {
        return new Transaction(id, buyOfferId, sellOfferId, buyerId, sellerId, quantity, unitPrice, createdAt,
                pricingStrategy, pricingDetails, status, lastUpdatedAt, statusReason, energyLosses);
    }

    /**
     * PROPOSED → ACCEPTED : validations préalables réussies.
     *
     * @param at date
     * @throws IllegalStateException si la transition est interdite
     */
    public void accept(Instant at) {
        transitionTo(TransactionStatus.ACCEPTED, at, null);
    }

    /**
     * ACCEPTED → EXECUTED : règlement effectué.
     *
     * @param at     date
     * @param losses pertes réseau calculées (kWh)
     * @throws IllegalStateException si la transaction n'est pas acceptée (protection contre la double exécution)
     */
    public void execute(Instant at, BigDecimal losses) {
        transitionTo(TransactionStatus.EXECUTED, at, null);
        if (losses != null) {
            this.energyLosses = losses;
        }
    }

    /**
     * → CANCELLED.
     *
     * @param at     date
     * @param reason motif d'annulation
     * @throws IllegalStateException si la transaction est déjà terminée
     */
    public void cancel(Instant at, String reason) {
        transitionTo(TransactionStatus.CANCELLED, at, reason);
    }

    /**
     * → REJECTED_NETWORK.
     *
     * @param at     date
     * @param reason motif du rejet réseau
     * @throws IllegalStateException si la transaction est déjà terminée
     */
    public void rejectByNetwork(Instant at, String reason) {
        transitionTo(TransactionStatus.REJECTED_NETWORK, at, reason);
    }

    private void transitionTo(TransactionStatus target, Instant at, String reason) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("Transition interdite pour la transaction " + id + " : "
                    + status + " -> " + target);
        }
        status = target;
        lastUpdatedAt = Objects.requireNonNull(at, "at");
        if (reason != null) {
            statusReason = reason;
        }
    }

    /** @return {@code true} si la transaction a été exécutée */
    public boolean isExecuted() {
        return status == TransactionStatus.EXECUTED;
    }

    /**
     * @param participantId participant
     * @return {@code true} si le participant est l'acheteur ou le vendeur
     */
    public boolean involves(String participantId) {
        return buyerId.equals(participantId) || sellerId.equals(participantId);
    }

    /** @return l'identifiant unique */
    public String getId() {
        return id;
    }

    /** @return l'identifiant de l'offre d'achat */
    public String getBuyOfferId() {
        return buyOfferId;
    }

    /** @return l'identifiant de l'offre de vente */
    public String getSellOfferId() {
        return sellOfferId;
    }

    /** @return l'identifiant de l'acheteur */
    public String getBuyerId() {
        return buyerId;
    }

    /** @return l'identifiant du vendeur */
    public String getSellerId() {
        return sellerId;
    }

    /** @return la quantité échangée (kWh) */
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

    /** @return la date de création */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @return la date du dernier changement de statut */
    public Instant getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    /** @return le statut courant */
    public TransactionStatus getStatus() {
        return status;
    }

    /** @return le nom de la stratégie tarifaire utilisée */
    public String getPricingStrategy() {
        return pricingStrategy;
    }

    /** @return l'explication du calcul du prix */
    public String getPricingDetails() {
        return pricingDetails;
    }

    /** @return le motif d'annulation ou de rejet, ou {@code null} */
    public String getStatusReason() {
        return statusReason;
    }

    /** @return les pertes réseau estimées (kWh) */
    public BigDecimal getEnergyLosses() {
        return energyLosses;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Transaction)) {
            return false;
        }
        return id.equals(((Transaction) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Transaction{" + id + ", " + sellerId + " -> " + buyerId + ", " + quantity.toPlainString()
                + " kWh @ " + unitPrice.toPlainString() + " = " + totalAmount.toPlainString() + " EUR, status="
                + status + (statusReason == null ? "" : ", reason=" + statusReason) + '}';
    }
}
