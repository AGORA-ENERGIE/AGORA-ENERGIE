package fr.ensta.agoraenergie.model.contract;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Time-of-Use (peak / off-peak) energy contract whose unit price and feed-in tariff
 * vary depending on the hour of the day.
 *
 * <p>Peak hours cover {@code [peakStartHour, peakEndHour)} (e.g., 07:00 to 21:59 when
 * {@code peakStartHour = 7} and {@code peakEndHour = 22}). Outside this interval,
 * the lower off-peak tariff applies. The feed-in tariff scales proportionally with the
 * active unit price using {@code feedInRateRatio}, incentivizing energy injection during peak demand.</p>
 */
public class VariableContract extends Contract {

    /** Contract type identifier. */
    public static final String CONTRACT_TYPE = "VARIABLE";

    /** Default inclusive start hour for peak period (07:00). */
    public static final int DEFAULT_PEAK_START_HOUR = 7;

    /** Default exclusive end hour for peak period (22:00). */
    public static final int DEFAULT_PEAK_END_HOUR = 22;

    /** Consumption unit price during peak hours in EUR/kWh. */
    private final double peakPrice;

    /** Consumption unit price during off-peak hours in EUR/kWh. */
    private final double offPeakPrice;

    /** Inclusive start hour of the peak period (0..23). */
    private final int peakStartHour;

    /** Exclusive end hour of the peak period (1..24, strictly greater than {@code peakStartHour}). */
    private final int peakEndHour;

    /** Ratio of the active unit price paid back for energy injection (within {@code [0.0, 1.0]}). */
    private final double feedInRateRatio;

    /**
     * Constructs a {@code VariableContract} with custom peak-hour boundaries.
     *
     * @param contractId             unique non-blank identifier of the contract
     * @param startDate              inclusive start date of validity
     * @param endDate                inclusive end date of validity
     * @param monthlySubscriptionFee fixed monthly subscription fee in euros ({@code >= 0})
     * @param peakPrice              unit price during peak hours in EUR/kWh ({@code > 0})
     * @param offPeakPrice           unit price during off-peak hours in EUR/kWh ({@code > 0}, {@code <= peakPrice})
     * @param peakStartHour          inclusive start hour of the peak window ({@code 0..23})
     * @param peakEndHour            exclusive end hour of the peak window ({@code 1..24}, {@code > peakStartHour})
     * @param feedInRateRatio        fraction of the current unit price awarded as feed-in tariff ({@code [0.0, 1.0]})
     * @throws IllegalArgumentException if any argument violates contract invariants
     */
    public VariableContract(
            String contractId,
            LocalDate startDate,
            LocalDate endDate,
            double monthlySubscriptionFee,
            double peakPrice,
            double offPeakPrice,
            int peakStartHour,
            int peakEndHour,
            double feedInRateRatio) {
        super(contractId, startDate, endDate, monthlySubscriptionFee);
        validateRate(peakPrice, "Peak price", true);
        validateRate(offPeakPrice, "Off-peak price", true);
        if (offPeakPrice > peakPrice) {
            throw new IllegalArgumentException("Off-peak price must not exceed peak price.");
        }
        if (peakStartHour < 0 || peakStartHour > 23) {
            throw new IllegalArgumentException("Peak start hour must be between 0 and 23.");
        }
        if (peakEndHour < 1 || peakEndHour > 24 || peakEndHour <= peakStartHour) {
            throw new IllegalArgumentException("Peak end hour must be between 1 and 24 and greater than start hour.");
        }
        if (Double.isNaN(feedInRateRatio) || Double.isInfinite(feedInRateRatio)
                || feedInRateRatio < 0.0 || feedInRateRatio > 1.0) {
            throw new IllegalArgumentException("Feed-in rate ratio must be between 0.0 and 1.0.");
        }
        this.peakPrice = peakPrice;
        this.offPeakPrice = offPeakPrice;
        this.peakStartHour = peakStartHour;
        this.peakEndHour = peakEndHour;
        this.feedInRateRatio = feedInRateRatio;
    }

    /**
     * Constructs a {@code VariableContract} using the default peak window (07:00 to 22:00).
     *
     * @param contractId             unique non-blank identifier of the contract
     * @param startDate              inclusive start date of validity
     * @param endDate                inclusive end date of validity
     * @param monthlySubscriptionFee fixed monthly subscription fee in euros ({@code >= 0})
     * @param peakPrice              unit price during peak hours in EUR/kWh ({@code > 0})
     * @param offPeakPrice           unit price during off-peak hours in EUR/kWh ({@code > 0}, {@code <= peakPrice})
     * @param feedInRateRatio        fraction of the current unit price awarded as feed-in tariff ({@code [0.0, 1.0]})
     * @throws IllegalArgumentException if any argument violates contract invariants
     */
    public VariableContract(
            String contractId,
            LocalDate startDate,
            LocalDate endDate,
            double monthlySubscriptionFee,
            double peakPrice,
            double offPeakPrice,
            double feedInRateRatio) {
        this(contractId, startDate, endDate, monthlySubscriptionFee,
                peakPrice, offPeakPrice, DEFAULT_PEAK_START_HOUR, DEFAULT_PEAK_END_HOUR, feedInRateRatio);
    }

    /**
     * Returns the peak-hour consumption unit price in EUR/kWh.
     *
     * @return the peak unit price
     */
    public double getPeakPrice() {
        return peakPrice;
    }

    /**
     * Returns the off-peak consumption unit price in EUR/kWh.
     *
     * @return the off-peak unit price
     */
    public double getOffPeakPrice() {
        return offPeakPrice;
    }

    /**
     * Returns the inclusive start hour of the peak window (0..23).
     *
     * @return the peak start hour
     */
    public int getPeakStartHour() {
        return peakStartHour;
    }

    /**
     * Returns the exclusive end hour of the peak window (1..24).
     *
     * @return the peak end hour
     */
    public int getPeakEndHour() {
        return peakEndHour;
    }

    /**
     * Returns the feed-in rate ratio applied to the active unit price.
     *
     * @return the feed-in rate ratio in {@code [0.0, 1.0]}
     */
    public double getFeedInRateRatio() {
        return feedInRateRatio;
    }

    /**
     * Determines whether the specified timestamp falls within the peak period.
     *
     * @param timestamp date and time to evaluate (non-null)
     * @return {@code true} if the hour of {@code timestamp} is in {@code [peakStartHour, peakEndHour)}
     * @throws IllegalArgumentException if {@code timestamp} is null
     */
    public boolean isPeakHour(LocalDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        int hour = timestamp.getHour();
        return hour >= peakStartHour && hour < peakEndHour;
    }

    @Override
    public double getUnitPrice(LocalDateTime timestamp) {
        return isPeakHour(timestamp) ? peakPrice : offPeakPrice;
    }

    @Override
    public double getFeedInTariff(LocalDateTime timestamp) {
        return getUnitPrice(timestamp) * feedInRateRatio;
    }

    @Override
    public String getContractType() {
        return CONTRACT_TYPE;
    }
}
