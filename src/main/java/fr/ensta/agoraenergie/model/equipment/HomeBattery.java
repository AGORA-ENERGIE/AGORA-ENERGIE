package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Domestic stationary battery unit capable of storing surplus renewable energy and
 * discharging it during deficits, while tracking charge/discharge cycles and capacity degradation.
 *
 * <p>Each energy transfer counts toward equivalent full charge/discharge cycles and reduces
 * effective usable capacity according to {@code degradationRatePerCycle} down to a floor
 * of {@value #MIN_HEALTH_RATIO} of the nominal capacity. When state of health drops below
 * {@value #HEALTH_WARNING_THRESHOLD}, a degradation alert is emitted to the hosting
 * {@link NetworkZone}.</p>
 */
public class HomeBattery extends StorageUnit {

    /** Default round-trip/single-way transfer efficiency (92%). */
    public static final double DEFAULT_EFFICIENCY = 0.92;

    /** Default fractional capacity degradation per equivalent full cycle (0.05%). */
    public static final double DEFAULT_DEGRADATION_RATE_PER_CYCLE = 0.0005;

    /** Minimum usable capacity ratio relative to nominal capacity (60%). */
    public static final double MIN_HEALTH_RATIO = 0.60;

    /** State-of-health threshold below which a maintenance alert is raised (80%). */
    public static final double HEALTH_WARNING_THRESHOLD = 0.80;

    /** Initial rated energy storage capacity in kWh. */
    private final double nominalCapacityKwh;

    /** Maximum energy that can be charged or discharged in a single one-hour step (kW). */
    private final double maxPowerKw;

    /** Energy transfer efficiency in {@code (0.0, 1.0]}. */
    private final double efficiency;

    /** Fractional capacity loss per equivalent full cycle in {@code [0.0, 0.1]}. */
    private final double degradationRatePerCycle;

    /** Current effective energy capacity in kWh after cycle degradation. */
    private double currentCapacityKwh;

    /** Currently stored energy level in kWh. */
    private double storedEnergyKwh;

    /** Accumulated equivalent full charge/discharge cycles. */
    private double cycleCount;

    /** Tracks whether a low-health alert has already been emitted to avoid duplicate spam. */
    private boolean healthAlertEmitted;

    /**
     * Constructs a {@code HomeBattery} with full physical parameters.
     *
     * @param id                      unique equipment identifier
     * @param name                    human-readable equipment name
     * @param networkZone             hosting network zone
     * @param nominalCapacityKwh      initial rated capacity in kWh ({@code > 0})
     * @param initialStoredKwh        starting stored energy in kWh ({@code [0, nominalCapacityKwh]})
     * @param maxPowerKw              maximum charge/discharge power per step in kW ({@code > 0})
     * @param efficiency              transfer efficiency in {@code (0.0, 1.0]}
     * @param degradationRatePerCycle capacity degradation ratio per full cycle in {@code [0.0, 0.1]}
     * @throws IllegalArgumentException if any argument violates physical constraints
     */
    public HomeBattery(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalCapacityKwh,
            double initialStoredKwh,
            double maxPowerKw,
            double efficiency,
            double degradationRatePerCycle) {
        super(id, name, networkZone);
        validatePositiveFinite(nominalCapacityKwh, "Nominal capacity");
        validatePositiveFinite(maxPowerKw, "Maximum power");
        if (Double.isNaN(initialStoredKwh) || Double.isInfinite(initialStoredKwh)
                || initialStoredKwh < 0.0 || initialStoredKwh > nominalCapacityKwh) {
            throw new IllegalArgumentException("Initial stored energy must be within [0, nominalCapacityKwh].");
        }
        if (Double.isNaN(efficiency) || Double.isInfinite(efficiency)
                || efficiency <= 0.0 || efficiency > 1.0) {
            throw new IllegalArgumentException("Efficiency must be in (0.0, 1.0].");
        }
        if (Double.isNaN(degradationRatePerCycle) || Double.isInfinite(degradationRatePerCycle)
                || degradationRatePerCycle < 0.0 || degradationRatePerCycle > 0.1) {
            throw new IllegalArgumentException("Degradation rate per cycle must be in [0.0, 0.1].");
        }
        this.nominalCapacityKwh = nominalCapacityKwh;
        this.currentCapacityKwh = nominalCapacityKwh;
        this.storedEnergyKwh = initialStoredKwh;
        this.maxPowerKw = maxPowerKw;
        this.efficiency = efficiency;
        this.degradationRatePerCycle = degradationRatePerCycle;
        this.cycleCount = 0.0;
        this.healthAlertEmitted = false;
    }

    /**
     * Constructs a {@code HomeBattery} using standard efficiency ({@value #DEFAULT_EFFICIENCY})
     * and degradation rate ({@value #DEFAULT_DEGRADATION_RATE_PER_CYCLE}).
     *
     * @param id                 unique equipment identifier
     * @param name               human-readable equipment name
     * @param networkZone        hosting network zone
     * @param nominalCapacityKwh initial rated capacity in kWh ({@code > 0})
     * @param initialStoredKwh   starting stored energy in kWh ({@code [0, nominalCapacityKwh]})
     * @param maxPowerKw         maximum charge/discharge power in kW ({@code > 0})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public HomeBattery(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalCapacityKwh,
            double initialStoredKwh,
            double maxPowerKw) {
        this(id, name, networkZone, nominalCapacityKwh, initialStoredKwh, maxPowerKw,
                DEFAULT_EFFICIENCY, DEFAULT_DEGRADATION_RATE_PER_CYCLE);
    }

    /**
     * Stores up to {@code quantity} kWh into the battery, respecting maximum charge power,
     * remaining capacity, and transfer efficiency.
     *
     * @param quantity candidate input energy in kWh (finite and {@code >= 0})
     * @return gross input energy effectively absorbed by the battery in kWh
     * @throws IllegalArgumentException if {@code quantity} is invalid
     */
    @Override
    public double store(double quantity) {
        validateNonNegativeFinite(quantity, "Charge quantity");
        if (!active || quantity == 0.0) {
            return 0.0;
        }
        double headroomKwh = Math.max(0.0, currentCapacityKwh - storedEnergyKwh);
        double maxInputAllowed = Math.min(maxPowerKw, headroomKwh / efficiency);
        double absorbedInput = Math.min(quantity, maxInputAllowed);
        double addedToStorage = absorbedInput * efficiency;

        storedEnergyKwh = Math.min(currentCapacityKwh, storedEnergyKwh + addedToStorage);
        recordThroughput(addedToStorage);
        return absorbedInput;
    }

    /**
     * Discharges up to {@code quantity} kWh from the battery, respecting maximum discharge power,
     * stored energy, and transfer efficiency.
     *
     * @param quantity requested delivered energy in kWh (finite and {@code >= 0})
     * @return net energy effectively delivered to the consumer/grid in kWh
     * @throws IllegalArgumentException if {@code quantity} is invalid
     */
    @Override
    public double discharge(double quantity) {
        validateNonNegativeFinite(quantity, "Discharge quantity");
        if (!active || quantity == 0.0 || storedEnergyKwh <= 0.0) {
            return 0.0;
        }
        double maxDeliverable = Math.min(maxPowerKw, storedEnergyKwh * efficiency);
        double deliveredOutput = Math.min(quantity, maxDeliverable);
        double drawnFromStorage = deliveredOutput / efficiency;

        storedEnergyKwh = Math.max(0.0, storedEnergyKwh - drawnFromStorage);
        recordThroughput(drawnFromStorage);
        return deliveredOutput;
    }

    @Override
    public double getStorageLevel() {
        return storedEnergyKwh;
    }

    /**
     * Returns the remaining energy headroom available for charging in kWh.
     *
     * @return available storage space in kWh
     */
    public double getRemainingCapacityKwh() {
        return Math.max(0.0, currentCapacityKwh - storedEnergyKwh);
    }

    /**
     * Returns the initial nominal rated capacity in kWh.
     *
     * @return nominal capacity in kWh
     */
    public double getNominalCapacityKwh() {
        return nominalCapacityKwh;
    }

    /**
     * Returns the current effective capacity in kWh after cycle degradation.
     *
     * @return current effective capacity in kWh
     */
    public double getCurrentCapacityKwh() {
        return currentCapacityKwh;
    }

    /**
     * Returns the maximum charge/discharge power in kW.
     *
     * @return maximum power in kW
     */
    public double getMaxPowerKw() {
        return maxPowerKw;
    }

    /**
     * Returns the transfer efficiency in {@code (0.0, 1.0]}.
     *
     * @return transfer efficiency
     */
    public double getEfficiency() {
        return efficiency;
    }

    /**
     * Returns the fractional degradation rate per equivalent full cycle.
     *
     * @return degradation rate per cycle
     */
    public double getDegradationRatePerCycle() {
        return degradationRatePerCycle;
    }

    /**
     * Returns the accumulated number of equivalent full charge/discharge cycles.
     *
     * @return equivalent full cycle count
     */
    public double getCycleCount() {
        return cycleCount;
    }

    /**
     * Returns the current State of Charge (SoC) as a ratio in {@code [0.0, 1.0]}.
     *
     * @return state of charge ratio
     */
    public double getStateOfCharge() {
        return currentCapacityKwh > 0.0 ? storedEnergyKwh / currentCapacityKwh : 0.0;
    }

    /**
     * Returns the current State of Health (SoH) as a ratio in {@code [MIN_HEALTH_RATIO, 1.0]}.
     *
     * @return state of health ratio
     */
    public double getStateOfHealth() {
        return currentCapacityKwh / nominalCapacityKwh;
    }

    private void recordThroughput(double internalEnergyKwh) {
        if (internalEnergyKwh <= 0.0) {
            return;
        }
        // One full cycle equals charging + discharging the full nominal capacity (2 * nominalCapacityKwh)
        double deltaCycles = internalEnergyKwh / (2.0 * nominalCapacityKwh);
        cycleCount += deltaCycles;
        double minCapacity = nominalCapacityKwh * MIN_HEALTH_RATIO;
        double degradedCapacity = nominalCapacityKwh * (1.0 - cycleCount * degradationRatePerCycle);
        currentCapacityKwh = Math.max(minCapacity, degradedCapacity);
        if (storedEnergyKwh > currentCapacityKwh) {
            storedEnergyKwh = currentCapacityKwh;
        }
        if (!healthAlertEmitted && getStateOfHealth() < HEALTH_WARNING_THRESHOLD) {
            healthAlertEmitted = true;
            networkZone.triggerAlert(
                    "HomeBattery " + id + " degradation warning: SoH dropped to "
                            + Math.round(getStateOfHealth() * 100.0) + "%");
        }
    }

    private static void validatePositiveFinite(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite positive number.");
        }
    }

    private static void validateNonNegativeFinite(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite non-negative number.");
        }
    }
}
