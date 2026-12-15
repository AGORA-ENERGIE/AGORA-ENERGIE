package fr.ensta.agoraenergie.model.market;

import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.time.LocalDateTime;

/**
 * Local stub representing a peer-to-peer buy or sell order submitted to the energy market.
 */
public class Offer {

    /**
     * Unique offer identifier.
     */
    private final String id;

    /**
     * Community member issuing this offer.
     */
    private final CommunityMember issuer;

    /**
     * Direction of the offer ({@link OfferType#BUY} or {@link OfferType#SELL}).
     */
    private final OfferType type;

    /**
     * Offered or requested energy quantity in kWh.
     */
    private final double quantity;

    /**
     * Limit price in EUR/kWh (maximum for BUY, minimum for SELL).
     */
    private final double limitPrice;

    /**
     * Creation timestamp of the offer.
     */
    private final LocalDateTime timestamp;

    /**
     * Creates a new peer-to-peer market offer.
     *
     * @param id         unique offer identifier
     * @param issuer     issuing community member
     * @param type       offer direction
     * @param quantity   energy quantity in kWh (must be positive)
     * @param limitPrice limit unit price in EUR/kWh (must be non-negative)
     * @param timestamp  submission timestamp
     * @throws IllegalArgumentException if any argument is invalid
     */
    public Offer(
            String id,
            CommunityMember issuer,
            OfferType type,
            double quantity,
            double limitPrice,
            LocalDateTime timestamp) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Offer id must not be null or blank");
        }
        if (issuer == null || type == null || timestamp == null) {
            throw new IllegalArgumentException("Offer issuer, type, and timestamp must not be null");
        }
        if (quantity <= 0.0 || limitPrice < 0.0) {
            throw new IllegalArgumentException("Offer quantity must be positive and limitPrice non-negative");
        }
        this.id = id;
        this.issuer = issuer;
        this.type = type;
        this.quantity = quantity;
        this.limitPrice = limitPrice;
        this.timestamp = timestamp;
    }

    /**
     * Returns the offer identifier.
     *
     * @return offer identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the member who submitted this offer.
     *
     * @return issuing member
     */
    public CommunityMember getIssuer() {
        return issuer;
    }

    /**
     * Returns the direction of this offer.
     *
     * @return offer type
     */
    public OfferType getType() {
        return type;
    }

    /**
     * Returns the energy quantity in kWh.
     *
     * @return energy quantity in kWh
     */
    public double getQuantity() {
        return quantity;
    }

    /**
     * Returns the limit unit price in EUR/kWh.
     *
     * @return limit price in EUR/kWh
     */
    public double getLimitPrice() {
        return limitPrice;
    }

    /**
     * Returns the submission timestamp.
     *
     * @return submission timestamp
     */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }
}
