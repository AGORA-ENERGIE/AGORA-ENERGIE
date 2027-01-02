package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Controllable;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;

/**
 * Bidirectional Vehicle-to-Grid (V2G) electric vehicle unit capable of charging from the
 * local network, storing energy in its traction battery, and injecting surplus energy back
 * into the community grid while preserving a minimum mobility reserve.
 *
 * <p>Implements {@link Controllable} so charging/discharging operations can be activated,
 * deactivated, or rescheduled to off-peak hours. Queries ambient temperature from the hosting
 * {@link NetworkZone} to apply cold-weather battery discharge derating below
 * {@value #COLD_WEATHER_THRESHOLD_CELSIUS} °C.</p>
 */
public class ElectricVehicleV2G extends LoadProductionUnit implements Controllable {

    /** Default minimum mobility reserve State of Charge (20%) protected from V2G discharge. */
    public static final double DEFAULT_MIN_RESERVE_SOC = 0.20;

    /** Default target State of Charge for charging sessions (80%). */
    public static final double DEFAULT_TARGET_SOC = 0.80;

    /** Ambient temperature threshold in °C below which cold-weather battery derating applies. */
    public static final double COLD_WEATHER_THRESHOLD_CELSIUS = -5.0;

    /** Power multiplier applied during extreme cold conditions (80% of rated discharge power). */
    public static final double COLD_WEATHER_DISCHARGE_FACTOR = 0.80;

    /** Traction battery energy capacity in kWh. */
    private final double batteryCapacityKwh;

    /** Maximum charging power in kW. */
    private final double maxChargePowerKw;

    /** Maximum V2G discharging power in kW. */
    private final double maxDischargePowerKw;

    /** Minimum State of Charge preserved for vehicle mobility ({@code [0.0, 1.0]}). */
    private final double minReserveSoc;

    /** Target State of Charge desired during charging ({@code [minReserveSoc, 1.0]}). */
    private final double targetSoc;

    /** Current energy stored in the vehicle battery in kWh. */
    private double storedEnergyKwh;

    /** Indicates whether the vehicle is physically plugged into a charging station. */
    private boolean pluggedIn;

    /** Indicates whether bidirectional V2G injection to the local grid is authorized. */
    private boolean v2gEnabled;

    /** Optional scheduled timestamp before which deferred charging will not start. */
    private LocalDateTime scheduledTime;

    /**
     * Constructs an {@code ElectricVehicleV2G} with full parameters.
     *
     * @param id                  unique equipment identifier
     * @param name                human-readable equipment name
     * @param networkZone         hosting network zone
     * @param batteryCapacityKwh  traction battery capacity in kWh ({@code > 0})
     * @param initialStoredKwh    initial stored energy in kWh ({@code [0, batteryCapacityKwh]})
     * @param maxChargePowerKw    maximum charging power in kW ({@code > 0})
     * @param maxDischargePowerKw maximum V2G discharge power in kW ({@code > 0})
     * @param minReserveSoc       minimum mobility reserve SoC in {@code [0.0, 1.0]}
     * @param targetSoc           target charging SoC in {@code [minReserveSoc, 1.0]}
     * @throws IllegalArgumentException if any argument violates physical constraints
     */
    public ElectricVehicleV2G(
            String id,
            String name,
            NetworkZone networkZone,
            double batteryCapacityKwh,
            double initialStoredKwh,
            double maxChargePowerKw,
            double maxDischargePowerKw,
            double minReserveSoc,
            double targetSoc) {
        super(id, name, networkZone);
        validatePositiveFinite(batteryCapacityKwh, "Battery capacity");
        validatePositiveFinite(maxChargePowerKw, "Max charge power");
        validatePositiveFinite(maxDischargePowerKw, "Max discharge power");
        if (Double.isNaN(initialStoredKwh) || Double.isInfinite(initialStoredKwh)
                || initialStoredKwh < 0.0 || initialStoredKwh > batteryCapacityKwh) {
            throw new IllegalArgumentException("Initial stored energy must be within [0, batteryCapacityKwh].");
        }
        if (Double.isNaN(minReserveSoc) || Double.isInfinite(minReserveSoc)
                || minReserveSoc < 0.0 || minReserveSoc > 1.0) {
            throw new IllegalArgumentException("Minimum reserve SoC must be in [0.0, 1.0].");
        }
        if (Double.isNaN(targetSoc) || Double.isInfinite(targetSoc)
                || targetSoc < minReserveSoc || targetSoc > 1.0) {
            throw new IllegalArgumentException("Target SoC must be in [minReserveSoc, 1.0].");
        }
        this.batteryCapacityKwh = batteryCapacityKwh;
        this.storedEnergyKwh = initialStoredKwh;
        this.maxChargePowerKw = maxChargePowerKw;
        this.maxDischargePowerKw = maxDischargePowerKw;
        this.minReserveSoc = minReserveSoc;
        this.targetSoc = targetSoc;
        this.pluggedIn = true;
        this.v2gEnabled = true;
        this.scheduledTime = null;
    }

    /**
     * Constructs an {@code ElectricVehicleV2G} with default mobility reserve
     * ({@value #DEFAULT_MIN_RESERVE_SOC}) and target SoC ({@value #DEFAULT_TARGET_SOC}).
     *
     * @param id                  unique equipment identifier
     * @param name                human-readable equipment name
     * @param networkZone         hosting network zone
     * @param batteryCapacityKwh  traction battery capacity in kWh ({@code > 0})
     * @param initialStoredKwh    initial stored energy in kWh ({@code [0, batteryCapacityKwh]})
     * @param maxChargePowerKw    maximum charging power in kW ({@code > 0})
     * @param maxDischargePowerKw maximum V2G discharge power in kW ({@code > 0})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public ElectricVehicleV2G(
            String id,
            String name,
            NetworkZone networkZone,
            double batteryCapacityKwh,
            double initialStoredKwh,
            double maxChargePowerKw,
            double maxDischargePowerKw) {
        this(id, name, networkZone, batteryCapacityKwh, initialStoredKwh,
                maxChargePowerKw, maxDischargePowerKw, DEFAULT_MIN_RESERVE_SOC, DEFAULT_TARGET_SOC);
    }

    @Override
    public void activate() {
        this.active = true;
    }

    @Override
    public void deactivate() {
        this.active = false;
    }

    @Override
    public void reschedule(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Scheduled instant must not be null.");
        }
        this.scheduledTime = instant;
    }

    /**
     * Returns the scheduled start timestamp for deferred charging, or {@code null} if immediate.
     *
     * @return scheduled start timestamp or {@code null}
     */
    public LocalDateTime getScheduledTime() {
        return scheduledTime;
    }

    /**
     * Stores energy into the EV battery when active and plugged in.
     *
     * @param quantity candidate energy to charge in kWh ({@code >= 0})
     * @return energy effectively stored in kWh
     */
    @Override
    public double store(double quantity) {
        validateNonNegativeFinite(quantity, "Charge quantity");
        if (!active || !pluggedIn || quantity == 0.0) {
            return 0.0;
        }
        double headroom = Math.max(0.0, batteryCapacityKwh - storedEnergyKwh);
        double accepted = Math.min(quantity, Math.min(maxChargePowerKw, headroom));
        storedEnergyKwh += accepted;
        return accepted;
    }

    /**
     * Discharges energy from the EV battery back to the grid while respecting
     * the minimum mobility reserve {@code minReserveSoc}.
     *
     * @param quantity requested V2G discharge energy in kWh ({@code >= 0})
     * @return energy effectively injected into the local grid in kWh
     */
    @Override
    public double discharge(double quantity) {
        validateNonNegativeFinite(quantity, "Discharge quantity");
        if (!active || !pluggedIn || !v2gEnabled || quantity == 0.0) {
            return 0.0;
        }
        double availableAboveReserve = getAvailableV2gEnergy();
        double delivered = Math.min(quantity, Math.min(maxDischargePowerKw, availableAboveReserve));
        storedEnergyKwh -= delivered;
        return delivered;
    }

    @Override
    public double getStorageLevel() {
        return storedEnergyKwh;
    }

    /**
     * Injects available V2G energy above the mobility reserve into the local grid during
     * a one-hour step, applying cold-weather derating and alerting if ambient temperature
     * drops below {@value #COLD_WEATHER_THRESHOLD_CELSIUS} °C.
     *
     * @param instant simulation timestamp (non-null)
     * @return injected energy in kWh
     */
    @Override
    public double produceEnergy(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Simulation instant must not be null.");
        }
        if (!active || !pluggedIn || !v2gEnabled) {
            return 0.0;
        }
        double maxStepInjection = maxDischargePowerKw;
        double temperature = networkZone.getTemperature();
        if (temperature < COLD_WEATHER_THRESHOLD_CELSIUS) {
            maxStepInjection *= COLD_WEATHER_DISCHARGE_FACTOR;
            networkZone.triggerAlert(
                    "ElectricVehicleV2G " + id + " cold-weather V2G derating at " + temperature + " C");
        }
        return discharge(maxStepInjection);
    }

    @Override
    public double getProductionCapacity() {
        if (!active || !pluggedIn || !v2gEnabled) {
            return 0.0;
        }
        return Math.min(maxDischargePowerKw, getAvailableV2gEnergy());
    }

    /**
     * Consumes electricity to charge the EV toward {@code targetSoc} if active, plugged in,
     * and not deferred to a later {@code scheduledTime}.
     *
     * @param instant simulation timestamp (non-null)
     * @return energy consumed for charging in kWh
     */
    @Override
    public double consumeEnergy(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Simulation instant must not be null.");
        }
        if (!active || !pluggedIn) {
            return 0.0;
        }
        if (scheduledTime != null && instant.isBefore(scheduledTime)) {
            return 0.0;
        }
        double needed = getEnergyNeed();
        return store(needed);
    }

    @Override
    public double getEnergyNeed() {
        if (!active || !pluggedIn) {
            return 0.0;
        }
        double targetEnergyKwh = targetSoc * batteryCapacityKwh;
        double deficit = Math.max(0.0, targetEnergyKwh - storedEnergyKwh);
        return Math.min(maxChargePowerKw, deficit);
    }

    /**
     * Returns the energy currently stored above the protected mobility reserve in kWh.
     *
     * @return dischargeable V2G energy in kWh
     */
    public double getAvailableV2gEnergy() {
        double reserveEnergyKwh = minReserveSoc * batteryCapacityKwh;
        return Math.max(0.0, storedEnergyKwh - reserveEnergyKwh);
    }

    /**
     * Returns the current State of Charge in {@code [0.0, 1.0]}.
     *
     * @return state of charge ratio
     */
    public double getStateOfCharge() {
        return storedEnergyKwh / batteryCapacityKwh;
    }

    /**
     * Returns the traction battery capacity in kWh.
     *
     * @return battery capacity in kWh
     */
    public double getBatteryCapacityKwh() {
        return batteryCapacityKwh;
    }

    /**
     * Returns the maximum charging power in kW.
     *
     * @return max charging power in kW
     */
    public double getMaxChargePowerKw() {
        return maxChargePowerKw;
    }

    /**
     * Returns the maximum V2G discharge power in kW.
     *
     * @return max discharge power in kW
     */
    public double getMaxDischargePowerKw() {
        return maxDischargePowerKw;
    }

    /**
     * Returns the protected mobility reserve SoC ratio.
     *
     * @return minimum reserve SoC
     */
    public double getMinReserveSoc() {
        return minReserveSoc;
    }

    /**
     * Returns the target charging SoC ratio.
     *
     * @return target SoC
     */
    public double getTargetSoc() {
        return targetSoc;
    }

    /**
     * Indicates whether the vehicle is currently plugged into the local grid.
     *
     * @return {@code true} if plugged in
     */
    public boolean isPluggedIn() {
        return pluggedIn;
    }

    /**
     * Updates the physical plug-in status of the vehicle.
     *
     * @param pluggedIn {@code true} when connected to the charger
     */
    public void setPluggedIn(boolean pluggedIn) {
        this.pluggedIn = pluggedIn;
    }

    /**
     * Indicates whether bidirectional V2G injection is enabled.
     *
     * @return {@code true} if V2G discharge is allowed
     */
    public boolean isV2gEnabled() {
        return v2gEnabled;
    }

    /**
     * Enables or disables bidirectional V2G injection.
     *
     * @param v2gEnabled {@code true} to allow grid injection
     */
    public void setV2gEnabled(boolean v2gEnabled) {
        this.v2gEnabled = v2gEnabled;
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
