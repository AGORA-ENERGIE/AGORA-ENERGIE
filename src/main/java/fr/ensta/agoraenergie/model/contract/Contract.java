package fr.ensta.agoraenergie.model.contract;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Abstract base class representing an energy contract associated with a community member.
 *
 * <p>A contract defines a validity period, a fixed monthly subscription fee, an active status,
 * and polymorphic billing rules for both energy consumption and energy injection (feed-in).
 * Concrete subclasses specialize pricing policies according to the Open/Closed Principle (OCP).</p>
 */
public abstract class Contract {

    /** Unique identifier of this contract. */
    private final String contractId;

    /** Inclusive start date of contract validity. */
    private final LocalDate startDate;

    /** Inclusive end date of contract validity. */
    private final LocalDate endDate;

    /** Fixed monthly subscription fee in euros (must be non-negative). */
    private final double monthlySubscriptionFee;

    /** Indicates whether this contract is currently active (not manually terminated). */
    private boolean active;

    /**
     * Constructs a new energy contract with the given validity period and subscription fee.
     *
     * @param contractId             unique non-blank identifier of the contract
     * @param startDate              inclusive start date of the contract (non-null)
     * @param endDate                inclusive end date of the contract (non-null, not before {@code startDate})
     * @param monthlySubscriptionFee fixed monthly subscription fee in euros (must be {@code >= 0})
     * @throws IllegalArgumentException if any parameter violates contract invariants
     */
    protected Contract(String contractId, LocalDate startDate, LocalDate endDate, double monthlySubscriptionFee) {
        if (contractId == null || contractId.trim().isEmpty()) {
            throw new IllegalArgumentException("Contract ID must not be null or blank.");
        }
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start date and end date must not be null.");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must not be before start date.");
        }
        if (Double.isNaN(monthlySubscriptionFee) || Double.isInfinite(monthlySubscriptionFee)
                || monthlySubscriptionFee < 0.0) {
            throw new IllegalArgumentException("Monthly subscription fee must be a finite non-negative number.");
        }
        this.contractId = contractId.trim();
        this.startDate = startDate;
        this.endDate = endDate;
        this.monthlySubscriptionFee = monthlySubscriptionFee;
        this.active = true;
    }

    /**
     * Returns the unique identifier of this contract.
     *
     * @return the contract identifier
     */
    public String getContractId() {
        return contractId;
    }

    /**
     * Alias for {@link #getContractId()}.
     *
     * @return the contract identifier
     */
    public String getId() {
        return contractId;
    }

    /**
     * Returns the inclusive start date of this contract.
     *
     * @return the start date
     */
    public LocalDate getStartDate() {
        return startDate;
    }

    /**
     * Returns the inclusive end date of this contract.
     *
     * @return the end date
     */
    public LocalDate getEndDate() {
        return endDate;
    }

    /**
     * Returns the fixed monthly subscription fee in euros.
     *
     * @return the monthly subscription fee
     */
    public double getMonthlySubscriptionFee() {
        return monthlySubscriptionFee;
    }

    /**
     * Checks whether this contract has been manually terminated.
     *
     * @return {@code true} if the contract has been terminated, {@code false} otherwise
     */
    public boolean isTerminated() {
        return !active;
    }

    /**
     * Permanently terminates this contract before or at its end date.
     */
    public void terminate() {
        this.active = false;
    }

    /**
     * Checks whether this contract is expired on the specified date.
     *
     * @param date the reference date to check (non-null)
     * @return {@code true} if {@code date} is strictly after {@code endDate}
     * @throws IllegalArgumentException if {@code date} is null
     */
    public boolean isExpired(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("Reference date must not be null.");
        }
        return date.isAfter(endDate);
    }

    /**
     * Checks whether this contract is expired at the specified timestamp.
     *
     * @param instant the reference timestamp to check (non-null)
     * @return {@code true} if the date of {@code instant} is strictly after {@code endDate}
     * @throws IllegalArgumentException if {@code instant} is null
     */
    public boolean isExpired(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Reference instant must not be null.");
        }
        return isExpired(instant.toLocalDate());
    }

    /**
     * Checks whether this contract is active and valid on the specified date.
     *
     * @param date the reference date to check (non-null)
     * @return {@code true} if not terminated and {@code date} is within {@code [startDate, endDate]}
     * @throws IllegalArgumentException if {@code date} is null
     */
    public boolean isActiveOn(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("Reference date must not be null.");
        }
        return active && !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    /**
     * Validates that this contract is active and not expired on the specified date.
     *
     * @param date the billing or operation date (non-null)
     * @throws IllegalArgumentException if {@code date} is null
     * @throws IllegalStateException    if the contract is terminated, not yet started, or expired
     */
    protected void ensureActiveOn(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("Date must not be null.");
        }
        if (!active) {
            throw new IllegalStateException("Contract " + contractId + " has been terminated.");
        }
        if (date.isBefore(startDate)) {
            throw new IllegalStateException("Contract " + contractId + " is not yet active on " + date + ".");
        }
        if (isExpired(date)) {
            throw new IllegalStateException("Contract " + contractId + " expired on " + endDate + ".");
        }
    }

    /**
     * Validates that an energy amount is finite and non-negative.
     *
     * @param energyKwh the energy quantity in kWh
     * @throws IllegalArgumentException if {@code energyKwh} is negative, NaN, or infinite
     */
    protected static void validateNonNegativeEnergy(double energyKwh) {
        if (Double.isNaN(energyKwh) || Double.isInfinite(energyKwh) || energyKwh < 0.0) {
            throw new IllegalArgumentException("Energy amount must be a finite non-negative number.");
        }
    }

    /**
     * Validates that a monetary rate is finite and non-negative (optionally strictly positive).
     *
     * @param value            the numeric rate to check
     * @param fieldName        the descriptive field name for error reporting
     * @param strictlyPositive {@code true} if the rate must be strictly greater than zero
     * @throws IllegalArgumentException if validation fails
     */
    protected static void validateRate(double value, String fieldName, boolean strictlyPositive) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException(fieldName + " must be a finite number.");
        }
        if (strictlyPositive && value <= 0.0) {
            throw new IllegalArgumentException(fieldName + " must be strictly positive.");
        }
        if (!strictlyPositive && value < 0.0) {
            throw new IllegalArgumentException(fieldName + " must not be negative.");
        }
    }

    /**
     * Calculates the total cost in euros for consuming the specified amount of energy
     * at the given timestamp, enforcing contract validity.
     *
     * @param energyKwh energy consumed in kWh (must be {@code >= 0})
     * @param timestamp date and time of consumption (non-null)
     * @return total energy cost in euros
     * @throws IllegalArgumentException if {@code energyKwh} is invalid or {@code timestamp} is null
     * @throws IllegalStateException    if the contract is not active on {@code timestamp}
     */
    public final double calculateEnergyCost(double energyKwh, LocalDateTime timestamp) {
        validateNonNegativeEnergy(energyKwh);
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        ensureActiveOn(timestamp.toLocalDate());
        return energyKwh * getUnitPrice(timestamp);
    }

    /**
     * Calculates the total financial credit in euros earned for injecting the specified amount
     * of energy into the local grid at the given timestamp, enforcing contract validity.
     *
     * @param injectedKwh energy injected in kWh (must be {@code >= 0})
     * @param timestamp   date and time of injection (non-null)
     * @return total feed-in credit in euros
     * @throws IllegalArgumentException if {@code injectedKwh} is invalid or {@code timestamp} is null
     * @throws IllegalStateException    if the contract is not active on {@code timestamp}
     */
    public final double calculateFeedInCredit(double injectedKwh, LocalDateTime timestamp) {
        validateNonNegativeEnergy(injectedKwh);
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        ensureActiveOn(timestamp.toLocalDate());
        return injectedKwh * getFeedInTariff(timestamp);
    }

    /**
     * Returns the applicable consumption unit price in euros per kWh at the given timestamp.
     *
     * @param timestamp date and time to evaluate (non-null)
     * @return unit price in EUR/kWh
     * @throws IllegalArgumentException if {@code timestamp} is null
     */
    public abstract double getUnitPrice(LocalDateTime timestamp);

    /**
     * Returns the applicable feed-in (energy injection) tariff in euros per kWh at the given timestamp.
     *
     * @param timestamp date and time to evaluate (non-null)
     * @return feed-in tariff in EUR/kWh
     * @throws IllegalArgumentException if {@code timestamp} is null
     */
    public abstract double getFeedInTariff(LocalDateTime timestamp);

    /**
     * Returns the reference grid purchase price in EUR/kWh at the given timestamp,
     * delegating to {@link #getUnitPrice(LocalDateTime)}.
     *
     * @param timestamp date and time to evaluate (non-null)
     * @return purchase tariff in EUR/kWh
     */
    public double getGridBuyPrice(LocalDateTime timestamp) {
        return getUnitPrice(timestamp);
    }

    /**
     * Returns the reference grid feed-in price in EUR/kWh at the given timestamp,
     * delegating to {@link #getFeedInTariff(LocalDateTime)}.
     *
     * @param timestamp date and time to evaluate (non-null)
     * @return feed-in tariff in EUR/kWh
     */
    public double getGridSellPrice(LocalDateTime timestamp) {
        return getFeedInTariff(timestamp);
    }

    /**
     * Returns a short identifier of this contract type (e.g., {@code "FIXED"}, {@code "VARIABLE"}, {@code "COMMUNITY"}).
     *
     * @return the contract type name
     */
    public abstract String getContractType();

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Contract)) {
            return false;
        }
        Contract other = (Contract) obj;
        return Objects.equals(contractId, other.contractId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(contractId);
    }

    @Override
    public String toString() {
        return getClass().getSimpleName()
                + "{contractId='" + contractId + '\''
                + ", type='" + getContractType() + '\''
                + ", startDate=" + startDate
                + ", endDate=" + endDate
                + ", monthlySubscriptionFee=" + monthlySubscriptionFee
                + ", active=" + active + '}';
    }
}
