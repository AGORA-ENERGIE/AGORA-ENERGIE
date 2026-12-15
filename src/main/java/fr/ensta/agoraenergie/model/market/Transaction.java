package fr.ensta.agoraenergie.model.market;

import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.time.LocalDateTime;

/**
 * Local stub representing a peer-to-peer energy transaction between a seller and a buyer.
 */
public class Transaction {

    /**
     * Selling community member.
     */
    private final CommunityMember seller;

    /**
     * Buying community member.
     */
    private final CommunityMember buyer;

    /**
     * Traded energy quantity in kWh.
     */
    private final double quantity;

    /**
     * Clearing unit price in EUR/kWh.
     */
    private final double unitPrice;

    /**
     * Current status of this transaction.
     */
    private TransactionStatus status;

    /**
     * Execution or creation timestamp.
     */
    private final LocalDateTime timestamp;

    /**
     * Creates a new peer-to-peer energy transaction record.
     *
     * @param seller    selling member
     * @param buyer     buying member
     * @param quantity  traded quantity in kWh
     * @param unitPrice unit price in EUR/kWh
     * @param status    initial transaction status
     * @param timestamp transaction timestamp
     * @throws IllegalArgumentException if any argument is invalid
     */
    public Transaction(
            CommunityMember seller,
            CommunityMember buyer,
            double quantity,
            double unitPrice,
            TransactionStatus status,
            LocalDateTime timestamp) {
        if (seller == null || buyer == null || status == null || timestamp == null) {
            throw new IllegalArgumentException("Seller, buyer, status, and timestamp must not be null");
        }
        if (quantity <= 0.0 || unitPrice < 0.0) {
            throw new IllegalArgumentException("Quantity must be positive and unitPrice non-negative");
        }
        this.seller = seller;
        this.buyer = buyer;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.status = status;
        this.timestamp = timestamp;
    }

    /**
     * Returns the selling member.
     *
     * @return seller
     */
    public CommunityMember getSeller() {
        return seller;
    }

    /**
     * Returns the buying member.
     *
     * @return buyer
     */
    public CommunityMember getBuyer() {
        return buyer;
    }

    /**
     * Returns the traded energy quantity in kWh.
     *
     * @return quantity in kWh
     */
    public double getQuantity() {
        return quantity;
    }

    /**
     * Returns the clearing unit price in EUR/kWh.
     *
     * @return unit price in EUR/kWh
     */
    public double getUnitPrice() {
        return unitPrice;
    }

    /**
     * Returns the current transaction status.
     *
     * @return transaction status
     */
    public TransactionStatus getStatus() {
        return status;
    }

    /**
     * Updates the lifecycle status of this transaction.
     *
     * @param status new status
     * @throws IllegalArgumentException if status is null
     */
    public void setStatus(TransactionStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("Transaction status must not be null");
        }
        this.status = status;
    }

    /**
     * Returns the timestamp of this transaction.
     *
     * @return transaction timestamp
     */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
}
