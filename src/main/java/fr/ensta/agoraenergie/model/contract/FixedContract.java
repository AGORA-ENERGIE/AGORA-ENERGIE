package fr.ensta.agoraenergie.model.contract;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Energy contract offering a constant consumption unit price and a constant feed-in tariff
 * throughout the entire validity period, regardless of time of day or market fluctuations.
 */
public class FixedContract extends Contract {

    /** Contract type identifier. */
    public static final String CONTRACT_TYPE = "FIXED";

    /** Constant consumption unit price in EUR/kWh. */
    private final double fixedUnitPrice;

    /** Constant feed-in buyback tariff in EUR/kWh. */
    private final double fixedFeedInTariff;

    /**
     * Constructs a new {@code FixedContract}.
     *
     * @param contractId             unique non-blank identifier of the contract
     * @param startDate              inclusive start date of validity
     * @param endDate                inclusive end date of validity
     * @param monthlySubscriptionFee fixed monthly subscription fee in euros ({@code >= 0})
     * @param fixedUnitPrice         constant consumption unit price in EUR/kWh ({@code > 0})
     * @param fixedFeedInTariff      constant energy injection tariff in EUR/kWh ({@code >= 0})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public FixedContract(
            String contractId,
            LocalDate startDate,
            LocalDate endDate,
            double monthlySubscriptionFee,
            double fixedUnitPrice,
            double fixedFeedInTariff) {
        super(contractId, startDate, endDate, monthlySubscriptionFee);
        validateRate(fixedUnitPrice, "Fixed unit price", true);
        validateRate(fixedFeedInTariff, "Fixed feed-in tariff", false);
        this.fixedUnitPrice = fixedUnitPrice;
        this.fixedFeedInTariff = fixedFeedInTariff;
    }

    /**
     * Returns the constant consumption unit price in EUR/kWh.
     *
     * @return the fixed unit price
     */
    public double getFixedUnitPrice() {
        return fixedUnitPrice;
    }

    /**
     * Returns the constant feed-in tariff in EUR/kWh.
     *
     * @return the fixed feed-in tariff
     */
    public double getFixedFeedInTariff() {
        return fixedFeedInTariff;
    }

    @Override
    public double getUnitPrice(LocalDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        return fixedUnitPrice;
    }

    @Override
    public double getFeedInTariff(LocalDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        return fixedFeedInTariff;
    }

    @Override
    public String getContractType() {
        return CONTRACT_TYPE;
    }
}
