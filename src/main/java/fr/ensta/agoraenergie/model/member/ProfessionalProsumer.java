package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.Contract;

import java.time.temporal.ChronoUnit;

/**
 * Professional prosumer (small business, commercial building, or condominium) participating
 * in the local energy community with higher energy volumes, larger credit limits, and
 * specific contractual constraints.
 *
 * <p>Professional contracts must span at least {@value #MIN_CONTRACT_DURATION_DAYS} days and
 * may carry a minimum monthly volume commitment with an under-commitment penalty tariff.</p>
 */
public class ProfessionalProsumer extends CommunityMember {

    /** Member profile type identifier. */
    public static final String MEMBER_TYPE = "PROFESSIONAL";

    /** Default maximum overdraft credit line for professional members in EUR. */
    public static final double DEFAULT_OVERDRAFT_LIMIT_EUR = 500.0;

    /** Default maximum single-step energy volume for professional connections in kWh. */
    public static final double DEFAULT_MAX_STEP_VOLUME_KWH = 250.0;

    /** Minimum required contract duration in calendar days for professional members. */
    public static final long MIN_CONTRACT_DURATION_DAYS = 90L;

    /** Official business or condominium registration identifier (e.g., SIRET). */
    private final String registrationNumber;

    /** Maximum energy volume in kWh allowed per simulation step. */
    private final double maxStepVolumeKwh;

    /** Minimum monthly energy volume commitment in kWh under professional terms. */
    private final double minimumMonthlyCommitmentKwh;

    /** Penalty fee in EUR per kWh applied to any shortfall below the monthly commitment. */
    private final double underCommitmentPenaltyPerKwh;

    /**
     * Constructs a {@code ProfessionalProsumer} with full commercial and contractual parameters.
     *
     * @param id                             unique non-blank member identifier
     * @param name                           company or condominium name
     * @param address                        physical site address
     * @param networkPositionKm              physical position along the local network feeder in km ({@code >= 0})
     * @param initialBalance                 starting account balance in EUR
     * @param overdraftLimit                 maximum allowed overdraft in EUR ({@code >= 0})
     * @param maxStepVolumeKwh               maximum single-step energy volume in kWh ({@code > 0})
     * @param contract                       active contract spanning at least {@value #MIN_CONTRACT_DURATION_DAYS} days
     * @param registrationNumber             non-blank business/condominium registration number
     * @param minimumMonthlyCommitmentKwh    minimum monthly volume commitment in kWh ({@code >= 0})
     * @param underCommitmentPenaltyPerKwh   penalty fee per kWh of shortfall in EUR/kWh ({@code >= 0})
     * @throws IllegalArgumentException if any argument or contractual constraint is invalid
     */
    public ProfessionalProsumer(
            String id,
            String name,
            String address,
            double networkPositionKm,
            double initialBalance,
            double overdraftLimit,
            double maxStepVolumeKwh,
            Contract contract,
            String registrationNumber,
            double minimumMonthlyCommitmentKwh,
            double underCommitmentPenaltyPerKwh) {
        super(id, name, address, networkPositionKm, initialBalance, overdraftLimit,
                validateProfessionalContract(contract));
        validateFinitePositive(maxStepVolumeKwh, "Max step volume");
        validateFiniteNonNegative(minimumMonthlyCommitmentKwh, "Minimum monthly commitment");
        validateFiniteNonNegative(underCommitmentPenaltyPerKwh, "Under-commitment penalty rate");
        this.registrationNumber = requireNonBlank(registrationNumber, "Registration number");
        this.maxStepVolumeKwh = maxStepVolumeKwh;
        this.minimumMonthlyCommitmentKwh = minimumMonthlyCommitmentKwh;
        this.underCommitmentPenaltyPerKwh = underCommitmentPenaltyPerKwh;
    }

    /**
     * Constructs a {@code ProfessionalProsumer} with default professional overdraft
     * ({@value #DEFAULT_OVERDRAFT_LIMIT_EUR} EUR) and single-step capacity
     * ({@value #DEFAULT_MAX_STEP_VOLUME_KWH} kWh).
     *
     * @param id                           unique non-blank member identifier
     * @param name                         company or condominium name
     * @param address                      physical site address
     * @param networkPositionKm            physical position along the local network feeder in km ({@code >= 0})
     * @param initialBalance               starting account balance in EUR
     * @param contract                     active contract spanning at least {@value #MIN_CONTRACT_DURATION_DAYS} days
     * @param registrationNumber           non-blank business/condominium registration number
     * @param minimumMonthlyCommitmentKwh  minimum monthly volume commitment in kWh ({@code >= 0})
     * @param underCommitmentPenaltyPerKwh penalty fee per kWh of shortfall in EUR/kWh ({@code >= 0})
     * @throws IllegalArgumentException if any argument or contractual constraint is invalid
     */
    public ProfessionalProsumer(
            String id,
            String name,
            String address,
            double networkPositionKm,
            double initialBalance,
            Contract contract,
            String registrationNumber,
            double minimumMonthlyCommitmentKwh,
            double underCommitmentPenaltyPerKwh) {
        this(id, name, address, networkPositionKm, initialBalance,
                DEFAULT_OVERDRAFT_LIMIT_EUR, DEFAULT_MAX_STEP_VOLUME_KWH,
                contract, registrationNumber, minimumMonthlyCommitmentKwh, underCommitmentPenaltyPerKwh);
    }

    /**
     * Returns the official business or condominium registration number.
     *
     * @return registration number
     */
    public String getRegistrationNumber() {
        return registrationNumber;
    }

    /**
     * Returns the contractual minimum monthly energy volume commitment in kWh.
     *
     * @return minimum monthly commitment in kWh
     */
    public double getMinimumMonthlyCommitmentKwh() {
        return minimumMonthlyCommitmentKwh;
    }

    /**
     * Returns the penalty fee applied per kWh below the monthly volume commitment.
     *
     * @return penalty rate in EUR/kWh
     */
    public double getUnderCommitmentPenaltyPerKwh() {
        return underCommitmentPenaltyPerKwh;
    }

    /**
     * Computes the contractual penalty in EUR if actual monthly volume falls below
     * {@link #minimumMonthlyCommitmentKwh}.
     *
     * @param actualMonthlyVolumeKwh actual monthly volume traded/consumed in kWh ({@code >= 0})
     * @return penalty amount in EUR ({@code 0.0} when commitment is met or exceeded)
     * @throws IllegalArgumentException if {@code actualMonthlyVolumeKwh} is negative or non-finite
     */
    public double calculateCommitmentPenalty(double actualMonthlyVolumeKwh) {
        validateFiniteNonNegative(actualMonthlyVolumeKwh, "Actual monthly volume");
        if (actualMonthlyVolumeKwh >= minimumMonthlyCommitmentKwh) {
            return 0.0;
        }
        return (minimumMonthlyCommitmentKwh - actualMonthlyVolumeKwh) * underCommitmentPenaltyPerKwh;
    }

    /**
     * Computes and debits any under-commitment contractual penalty for the month from this
     * professional member's balance.
     *
     * @param actualMonthlyVolumeKwh actual monthly volume in kWh ({@code >= 0})
     * @return penalty debited in EUR
     * @throws IllegalArgumentException if {@code actualMonthlyVolumeKwh} is invalid
     * @throws IllegalStateException    if debiting the penalty breaches the overdraft limit
     */
    public double applyMonthlyCommitmentPenalty(double actualMonthlyVolumeKwh) {
        double penalty = calculateCommitmentPenalty(actualMonthlyVolumeKwh);
        if (penalty > 0.0) {
            debit(penalty);
        }
        return penalty;
    }

    @Override
    protected void validateContract(Contract candidate) {
        validateProfessionalContract(candidate);
    }

    @Override
    public String getMemberType() {
        return MEMBER_TYPE;
    }

    @Override
    public double getMaxStepVolumeKwh() {
        return maxStepVolumeKwh;
    }

    private static Contract validateProfessionalContract(Contract candidate) {
        if (candidate == null) {
            throw new IllegalArgumentException("Member contract must not be null.");
        }
        long durationDays = ChronoUnit.DAYS.between(candidate.getStartDate(), candidate.getEndDate());
        if (durationDays < MIN_CONTRACT_DURATION_DAYS) {
            throw new IllegalArgumentException(
                    "Professional contracts must span at least " + MIN_CONTRACT_DURATION_DAYS
                            + " days (got " + durationDays + " days).");
        }
        return candidate;
    }
}
