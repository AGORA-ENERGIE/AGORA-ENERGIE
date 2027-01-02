package fr.ensta.agoraenergie.model.contract;

import java.time.LocalDateTime;

/**
 * Local stub representing an energy supply and feed-in contract held by a community member.
 */
public abstract class Contract {

    /**
     * Unique contract identifier.
     */
    private final String id;

    /**
     * Reference tariff for buying electricity from the public grid in EUR/kWh.
     */
    private final double gridBuyPrice;

    /**
     * Reference feed-in tariff for selling surplus electricity to the public grid in EUR/kWh.
     */
    private final double gridSellPrice;

    /**
     * Optional contract expiration timestamp ({@code null} means open-ended).
     */
    private final LocalDateTime expirationDate;

    /**
     * Creates a base contract stub.
     *
     * @param id             unique contract identifier
     * @param gridBuyPrice   grid purchase price in EUR/kWh
     * @param gridSellPrice  grid feed-in price in EUR/kWh
     * @param expirationDate contract expiration date, or {@code null} if open-ended
     * @throws IllegalArgumentException if id is null/blank or prices are negative
     */
    protected Contract(String id, double gridBuyPrice, double gridSellPrice, LocalDateTime expirationDate) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Contract id must not be null or blank");
        }
        if (gridBuyPrice < 0.0 || gridSellPrice < 0.0) {
            throw new IllegalArgumentException("Contract prices must be non-negative");
        }
        this.id = id;
        this.gridBuyPrice = gridBuyPrice;
        this.gridSellPrice = gridSellPrice;
        this.expirationDate = expirationDate;
    }

    /**
     * Returns the contract identifier.
     *
     * @return contract identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Checks whether this contract has expired at the given simulation instant.
     *
     * @param instant simulation timestamp
     * @return {@code true} if expired, {@code false} otherwise
     */
    public boolean isExpired(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Instant must not be null");
        }
        return expirationDate != null && instant.isAfter(expirationDate);
    }

    /**
     * Returns the public grid purchase price applicable at the given instant.
     *
     * @param instant simulation timestamp
     * @return purchase tariff in EUR/kWh
     */
    public double getGridBuyPrice(LocalDateTime instant) {
        return gridBuyPrice;
    }

    /**
     * Returns the public grid feed-in tariff applicable at the given instant.
     *
     * @param instant simulation timestamp
     * @return feed-in tariff in EUR/kWh
     */
    public double getGridSellPrice(LocalDateTime instant) {
        return gridSellPrice;
    }

    /**
     * Returns the contract expiration timestamp, if any.
     *
     * @return expiration timestamp or {@code null}
     */
    public LocalDateTime getExpirationDate() {
        return expirationDate;
    }
}
