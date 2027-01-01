package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;

/**
 * Programmable domestic hot-water tank heater whose energy demand adapts to both the
 * tank water temperature deficit and the ambient temperature queried from the hosting
 * {@link NetworkZone}.
 *
 * <p>When ambient temperature drops below {@value #FROST_ALERT_TEMPERATURE_CELSIUS} °C,
 * a frost-protection alert is emitted to the {@link NetworkZone} and heating power increases
 * to compensate for higher standby thermal losses.</p>
 */
public class WaterHeater extends ProgrammableAppliance {

    /** Specific heat conversion factor: kWh needed to raise 1 liter of water by 1 °C. */
    public static final double KWH_PER_LITER_DEGREE = 1.0 / 860.0;

    /** Reference ambient temperature in °C where no extra cold-weather thermal loss applies. */
    public static final double REFERENCE_AMBIENT_TEMP_C = 20.0;

    /** Ambient temperature threshold in °C triggering a frost-protection alert. */
    public static final double FROST_ALERT_TEMPERATURE_CELSIUS = 0.0;

    /** Extra heating power factor per degree below {@link #REFERENCE_AMBIENT_TEMP_C} (1%/°C). */
    public static final double COLD_LOSS_FACTOR_PER_DEGREE = 0.01;

    /** Maximum cold-weather power boost multiplier (125%). */
    public static final double MAX_COLD_BOOST_MULTIPLIER = 1.25;

    /** Hot-water tank volume in liters. */
    private final double tankCapacityLiters;

    /** Target hot-water temperature in degrees Celsius. */
    private final double targetWaterTempC;

    /** Current tank water temperature in degrees Celsius. */
    private double currentWaterTempC;

    /**
     * Constructs a new {@code WaterHeater}.
     *
     * @param id                          unique equipment identifier
     * @param name                        human-readable equipment name
     * @param networkZone                 hosting network zone
     * @param nominalPowerKw              nominal heating element power in kW ({@code > 0})
     * @param maxAcceptablePriceEurPerKwh price ceiling in EUR/kWh ({@code >= 0})
     * @param cycleDurationHours          heating cycle duration in hours ({@code >= 1})
     * @param tankCapacityLiters          tank volume in liters ({@code > 0})
     * @param initialWaterTempC           initial water temperature in °C ({@code [0, 95]})
     * @param targetWaterTempC            target water temperature in °C ({@code [30, 85]})
     * @throws IllegalArgumentException if any argument violates physical constraints
     */
    public WaterHeater(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalPowerKw,
            double maxAcceptablePriceEurPerKwh,
            int cycleDurationHours,
            double tankCapacityLiters,
            double initialWaterTempC,
            double targetWaterTempC) {
        super(id, name, networkZone, nominalPowerKw, maxAcceptablePriceEurPerKwh, cycleDurationHours);
        if (Double.isNaN(tankCapacityLiters) || Double.isInfinite(tankCapacityLiters)
                || tankCapacityLiters <= 0.0) {
            throw new IllegalArgumentException("Tank capacity must be a finite positive number.");
        }
        if (Double.isNaN(initialWaterTempC) || Double.isInfinite(initialWaterTempC)
                || initialWaterTempC < 0.0 || initialWaterTempC > 95.0) {
            throw new IllegalArgumentException("Initial water temperature must be within [0, 95] C.");
        }
        if (Double.isNaN(targetWaterTempC) || Double.isInfinite(targetWaterTempC)
                || targetWaterTempC < 30.0 || targetWaterTempC > 85.0) {
            throw new IllegalArgumentException("Target water temperature must be within [30, 85] C.");
        }
        this.tankCapacityLiters = tankCapacityLiters;
        this.currentWaterTempC = initialWaterTempC;
        this.targetWaterTempC = targetWaterTempC;
    }

    /**
     * Returns the tank capacity in liters.
     *
     * @return tank capacity in liters
     */
    public double getTankCapacityLiters() {
        return tankCapacityLiters;
    }

    /**
     * Returns the target hot-water temperature in degrees Celsius.
     *
     * @return target temperature in °C
     */
    public double getTargetWaterTempC() {
        return targetWaterTempC;
    }

    /**
     * Returns the current water temperature inside the tank in degrees Celsius.
     *
     * @return current water temperature in °C
     */
    public double getCurrentWaterTempC() {
        return currentWaterTempC;
    }

    /**
     * Simulates tank cooling due to hot-water draw or standby thermal losses, restarting
     * the heating cycle if water falls below {@code targetWaterTempC}.
     *
     * @param temperatureDropC temperature drop in degrees Celsius (finite and {@code >= 0})
     * @throws IllegalArgumentException if {@code temperatureDropC} is negative or non-finite
     */
    public void coolDown(double temperatureDropC) {
        if (Double.isNaN(temperatureDropC) || Double.isInfinite(temperatureDropC) || temperatureDropC < 0.0) {
            throw new IllegalArgumentException("Temperature drop must be a finite non-negative number.");
        }
        currentWaterTempC = Math.max(0.0, currentWaterTempC - temperatureDropC);
        if (currentWaterTempC < targetWaterTempC && remainingCycleHours == 0) {
            resetCycle();
        }
    }

    @Override
    protected double computeStepPowerKw() {
        double tempDeficit = Math.max(0.0, targetWaterTempC - currentWaterTempC);
        if (tempDeficit == 0.0) {
            return 0.0;
        }
        double ambientTemp = networkZone.getTemperature();
        double coldBoost = 1.0;
        if (ambientTemp < REFERENCE_AMBIENT_TEMP_C) {
            double extra = (REFERENCE_AMBIENT_TEMP_C - ambientTemp) * COLD_LOSS_FACTOR_PER_DEGREE;
            coldBoost = Math.min(MAX_COLD_BOOST_MULTIPLIER, 1.0 + extra);
        }
        double maxHeatingEnergy = nominalPowerKw * coldBoost;
        double thermalEnergyRequired = tempDeficit * tankCapacityLiters * KWH_PER_LITER_DEGREE;
        return Math.min(maxHeatingEnergy, thermalEnergyRequired);
    }

    @Override
    protected void onStepConsumed(double consumedKwh, LocalDateTime instant) {
        double ambientTemp = networkZone.getTemperature();
        if (ambientTemp < FROST_ALERT_TEMPERATURE_CELSIUS) {
            networkZone.triggerAlert(
                    "WaterHeater " + id + " frost-protection mode active at ambient " + ambientTemp + " C");
        }
        if (consumedKwh > 0.0) {
            double deltaT = consumedKwh / (tankCapacityLiters * KWH_PER_LITER_DEGREE);
            currentWaterTempC = Math.min(targetWaterTempC, currentWaterTempC + deltaT);
        }
    }
}
