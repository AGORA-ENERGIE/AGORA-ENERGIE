package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.Contract;

/**
 * Residential household prosumer participating in the local energy community
 * (typically equipped with rooftop solar panels and/or a domestic battery).
 *
 * <p>Residential prosumers have a modest overdraft cushion and lower single-step energy
 * volume limits compared to professional prosumers, and may qualify for community
 * self-consumption incentives when equipped with local solar or battery assets.</p>
 */
public class ResidentialProsumer extends CommunityMember {

    /** Member profile type identifier. */
    public static final String MEMBER_TYPE = "RESIDENTIAL";

    /** Default maximum overdraft cushion for residential households in EUR. */
    public static final double DEFAULT_OVERDRAFT_LIMIT_EUR = 50.0;

    /** Default maximum single-step energy volume for residential connections in kWh. */
    public static final double DEFAULT_MAX_STEP_VOLUME_KWH = 30.0;

    /** Number of occupants in the residential household ({@code >= 1}). */
    private final int householdSize;

    /** Maximum energy volume in kWh allowed per simulation step for this household. */
    private final double maxStepVolumeKwh;

    /** Indicates whether this household owns solar generation equipment. */
    private boolean solarEquipped;

    /** Indicates whether this household owns domestic energy storage equipment. */
    private boolean batteryEquipped;

    /**
     * Constructs a {@code ResidentialProsumer} with full configuration.
     *
     * @param id                unique non-blank member identifier
     * @param name              household display name
     * @param address           physical residential address
     * @param networkPositionKm physical position along the local network feeder in km ({@code >= 0})
     * @param initialBalance    starting account balance in EUR
     * @param overdraftLimit    maximum allowed overdraft in EUR ({@code >= 0})
     * @param maxStepVolumeKwh  maximum single-step energy volume in kWh ({@code > 0})
     * @param contract          active energy contract (non-null)
     * @param householdSize     number of occupants in the household ({@code >= 1})
     * @param solarEquipped     {@code true} if the household has solar panels
     * @param batteryEquipped   {@code true} if the household has a home battery
     * @throws IllegalArgumentException if any argument violates invariants
     */
    public ResidentialProsumer(
            String id,
            String name,
            String address,
            double networkPositionKm,
            double initialBalance,
            double overdraftLimit,
            double maxStepVolumeKwh,
            Contract contract,
            int householdSize,
            boolean solarEquipped,
            boolean batteryEquipped) {
        super(id, name, address, networkPositionKm, initialBalance, overdraftLimit, contract);
        validateFinitePositive(maxStepVolumeKwh, "Max step volume");
        if (householdSize < 1) {
            throw new IllegalArgumentException("Household size must be at least 1.");
        }
        this.maxStepVolumeKwh = maxStepVolumeKwh;
        this.householdSize = householdSize;
        this.solarEquipped = solarEquipped;
        this.batteryEquipped = batteryEquipped;
    }

    /**
     * Constructs a {@code ResidentialProsumer} with standard residential overdraft
     * ({@value #DEFAULT_OVERDRAFT_LIMIT_EUR} EUR) and single-step capacity
     * ({@value #DEFAULT_MAX_STEP_VOLUME_KWH} kWh).
     *
     * @param id                unique non-blank member identifier
     * @param name              household display name
     * @param address           physical residential address
     * @param networkPositionKm physical position along the local network feeder in km ({@code >= 0})
     * @param initialBalance    starting account balance in EUR
     * @param contract          active energy contract (non-null)
     * @param householdSize     number of occupants in the household ({@code >= 1})
     * @param solarEquipped     {@code true} if the household has solar panels
     * @param batteryEquipped   {@code true} if the household has a home battery
     * @throws IllegalArgumentException if any argument violates invariants
     */
    public ResidentialProsumer(
            String id,
            String name,
            String address,
            double networkPositionKm,
            double initialBalance,
            Contract contract,
            int householdSize,
            boolean solarEquipped,
            boolean batteryEquipped) {
        this(id, name, address, networkPositionKm, initialBalance,
                DEFAULT_OVERDRAFT_LIMIT_EUR, DEFAULT_MAX_STEP_VOLUME_KWH,
                contract, householdSize, solarEquipped, batteryEquipped);
    }

    /**
     * Returns the number of occupants in this residential household.
     *
     * @return household size
     */
    public int getHouseholdSize() {
        return householdSize;
    }

    /**
     * Indicates whether this household is equipped with solar panels.
     *
     * @return {@code true} if solar-equipped
     */
    public boolean isSolarEquipped() {
        return solarEquipped;
    }

    /**
     * Updates whether this household is equipped with solar panels.
     *
     * @param solarEquipped {@code true} if solar panels are installed
     */
    public void setSolarEquipped(boolean solarEquipped) {
        this.solarEquipped = solarEquipped;
    }

    /**
     * Indicates whether this household is equipped with a domestic battery.
     *
     * @return {@code true} if battery-equipped
     */
    public boolean isBatteryEquipped() {
        return batteryEquipped;
    }

    /**
     * Updates whether this household is equipped with a domestic battery.
     *
     * @param batteryEquipped {@code true} if a home battery is installed
     */
    public void setBatteryEquipped(boolean batteryEquipped) {
        this.batteryEquipped = batteryEquipped;
    }

    /**
     * Checks whether this household qualifies for local prosumer incentives
     * (requires at least solar generation or domestic storage equipment).
     *
     * @return {@code true} if eligible for prosumer incentives
     */
    public boolean isEligibleForCommunityIncentive() {
        return solarEquipped || batteryEquipped;
    }

    @Override
    public String getMemberType() {
        return MEMBER_TYPE;
    }

    @Override
    public double getMaxStepVolumeKwh() {
        return maxStepVolumeKwh;
    }
}
