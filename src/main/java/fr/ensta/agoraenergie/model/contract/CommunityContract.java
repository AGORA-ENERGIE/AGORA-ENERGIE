package fr.ensta.agoraenergie.model.contract;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Preferential energy contract designed for local energy community (CEL) members.
 *
 * <p>A {@code CommunityContract} encourages local collective self-consumption by applying
 * a preferential discount ({@code localDiscountRate}) on the base unit price and rewarding
 * local energy sharing with an additional per-kWh bonus ({@code communityBonusRate}) on top
 * of the base feed-in tariff.</p>
 */
public class CommunityContract extends Contract {

    /** Contract type identifier. */
    public static final String CONTRACT_TYPE = "COMMUNITY";

    /** Reference base unit price before the local community discount (EUR/kWh). */
    private final double baseUnitPrice;

    /** Preferential discount rate applied to consumption, within {@code [0.0, 1.0)}. */
    private final double localDiscountRate;

    /** Base feed-in tariff in EUR/kWh before the community sharing bonus. */
    private final double baseFeedInTariff;

    /** Extra bonus in EUR/kWh awarded for injecting renewable energy into the community. */
    private final double communityBonusRate;

    /**
     * Constructs a new {@code CommunityContract}.
     *
     * @param contractId             unique non-blank identifier of the contract
     * @param startDate              inclusive start date of validity
     * @param endDate                inclusive end date of validity
     * @param monthlySubscriptionFee fixed monthly subscription fee in euros ({@code >= 0})
     * @param baseUnitPrice          reference unit price in EUR/kWh ({@code > 0})
     * @param localDiscountRate      discount rate applied to local consumption ({@code [0.0, 1.0)})
     * @param baseFeedInTariff       base feed-in tariff in EUR/kWh ({@code >= 0})
     * @param communityBonusRate     extra community sharing bonus in EUR/kWh ({@code >= 0})
     * @throws IllegalArgumentException if any argument violates contract invariants
     */
    public CommunityContract(
            String contractId,
            LocalDate startDate,
            LocalDate endDate,
            double monthlySubscriptionFee,
            double baseUnitPrice,
            double localDiscountRate,
            double baseFeedInTariff,
            double communityBonusRate) {
        super(contractId, startDate, endDate, monthlySubscriptionFee);
        validateRate(baseUnitPrice, "Base unit price", true);
        if (Double.isNaN(localDiscountRate) || Double.isInfinite(localDiscountRate)
                || localDiscountRate < 0.0 || localDiscountRate >= 1.0) {
            throw new IllegalArgumentException("Local discount rate must be in [0.0, 1.0).");
        }
        validateRate(baseFeedInTariff, "Base feed-in tariff", false);
        validateRate(communityBonusRate, "Community bonus rate", false);
        this.baseUnitPrice = baseUnitPrice;
        this.localDiscountRate = localDiscountRate;
        this.baseFeedInTariff = baseFeedInTariff;
        this.communityBonusRate = communityBonusRate;
    }

    /**
     * Returns the reference base unit price before the community discount (EUR/kWh).
     *
     * @return the base unit price
     */
    public double getBaseUnitPrice() {
        return baseUnitPrice;
    }

    /**
     * Returns the preferential discount rate applied on consumption ({@code [0.0, 1.0)}).
     *
     * @return the local discount rate
     */
    public double getLocalDiscountRate() {
        return localDiscountRate;
    }

    /**
     * Returns the base feed-in tariff before the community bonus (EUR/kWh).
     *
     * @return the base feed-in tariff
     */
    public double getBaseFeedInTariff() {
        return baseFeedInTariff;
    }

    /**
     * Returns the community sharing bonus added to the feed-in tariff (EUR/kWh).
     *
     * @return the community bonus rate
     */
    public double getCommunityBonusRate() {
        return communityBonusRate;
    }

    /**
     * Calculates the monetary savings achieved on a given energy consumption thanks to the
     * community discount compared to the undiscounted base tariff.
     *
     * @param energyKwh energy consumed in kWh ({@code >= 0})
     * @param timestamp date and time of consumption (non-null)
     * @return savings in euros
     * @throws IllegalArgumentException if {@code energyKwh} is invalid or {@code timestamp} is null
     * @throws IllegalStateException    if the contract is not active on {@code timestamp}
     */
    public double calculateLocalSavings(double energyKwh, LocalDateTime timestamp) {
        validateNonNegativeEnergy(energyKwh);
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        ensureActiveOn(timestamp.toLocalDate());
        return energyKwh * baseUnitPrice * localDiscountRate;
    }

    @Override
    public double getUnitPrice(LocalDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        return baseUnitPrice * (1.0 - localDiscountRate);
    }

    @Override
    public double getFeedInTariff(LocalDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        return baseFeedInTariff + communityBonusRate;
    }

    @Override
    public String getContractType() {
        return CONTRACT_TYPE;
    }
}
