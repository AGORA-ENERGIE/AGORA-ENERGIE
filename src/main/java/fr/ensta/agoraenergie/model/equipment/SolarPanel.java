package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;

/**
 * Photovoltaic solar panel unit whose electrical output depends on installed surface area,
 * conversion efficiency, local solar irradiance, and ambient temperature read from the
 * hosting {@link NetworkZone}.
 *
 * <p>Above the standard test temperature ({@value #OPTIMAL_TEMPERATURE_CELSIUS} °C),
 * photovoltaic conversion efficiency decreases linearly by
 * {@value #TEMPERATURE_DERATING_PER_DEGREE} per degree Celsius down to a floor factor of
 * {@value #MIN_TEMPERATURE_FACTOR}. When ambient temperature reaches or exceeds
 * {@value #OVERHEAT_ALERT_THRESHOLD_CELSIUS} °C, an operational alert is emitted to the
 * hosting {@link NetworkZone}.</p>
 */
public class SolarPanel extends ProductionUnit {

    /** Standard Test Condition (STC) reference solar irradiance in kW/m^2. */
    public static final double STC_IRRADIANCE_KW_PER_M2 = 1.0;

    /** Standard Test Condition reference cell/ambient temperature in degrees Celsius. */
    public static final double OPTIMAL_TEMPERATURE_CELSIUS = 25.0;

    /** Relative efficiency loss per degree Celsius above {@link #OPTIMAL_TEMPERATURE_CELSIUS}. */
    public static final double TEMPERATURE_DERATING_PER_DEGREE = 0.004;

    /** Minimum temperature derating multiplier applied under extreme heat. */
    public static final double MIN_TEMPERATURE_FACTOR = 0.50;

    /** Ambient temperature threshold in degrees Celsius that triggers a zone overheating alert. */
    public static final double OVERHEAT_ALERT_THRESHOLD_CELSIUS = 45.0;

    /** Installed photovoltaic surface area in square meters. */
    private final double surfaceAreaM2;

    /** Photovoltaic conversion efficiency in {@code (0.0, 1.0]}. */
    private final double efficiency;

    /** Nominal rated peak capacity in kW under Standard Test Conditions. */
    private final double nominalCapacityKw;

    /**
     * Creates a new solar panel connected to the given network zone.
     *
     * @param id            unique equipment identifier
     * @param name          human-readable equipment name
     * @param networkZone   hosting network zone providing irradiance and temperature data
     * @param surfaceAreaM2 installed solar panel area in square meters (must be {@code > 0})
     * @param efficiency    conversion efficiency in {@code (0.0, 1.0]}
     * @throws IllegalArgumentException if any argument is invalid
     */
    public SolarPanel(
            String id,
            String name,
            NetworkZone networkZone,
            double surfaceAreaM2,
            double efficiency) {
        super(id, name, networkZone);
        if (Double.isNaN(surfaceAreaM2) || Double.isInfinite(surfaceAreaM2) || surfaceAreaM2 <= 0.0) {
            throw new IllegalArgumentException("Surface area must be a finite positive number.");
        }
        if (Double.isNaN(efficiency) || Double.isInfinite(efficiency)
                || efficiency <= 0.0 || efficiency > 1.0) {
            throw new IllegalArgumentException("Efficiency must be in (0.0, 1.0].");
        }
        this.surfaceAreaM2 = surfaceAreaM2;
        this.efficiency = efficiency;
        this.nominalCapacityKw = surfaceAreaM2 * efficiency * STC_IRRADIANCE_KW_PER_M2;
    }

    /**
     * Returns the installed photovoltaic surface area in square meters.
     *
     * @return surface area in m^2
     */
    public double getSurfaceAreaM2() {
        return surfaceAreaM2;
    }

    /**
     * Returns the photovoltaic conversion efficiency.
     *
     * @return efficiency in {@code (0.0, 1.0]}
     */
    public double getEfficiency() {
        return efficiency;
    }

    /**
     * Returns the nominal rated capacity in kW under Standard Test Conditions.
     *
     * @return nominal capacity in kW
     */
    public double getNominalCapacityKw() {
        return nominalCapacityKw;
    }

    /**
     * Computes energy produced during a one-hour simulation step at the given instant based on
     * solar irradiance and ambient temperature queried from the hosting {@link NetworkZone}.
     *
     * @param instant simulation timestamp (non-null)
     * @return produced electrical energy in kWh (capped at {@link #nominalCapacityKw})
     * @throws IllegalArgumentException if {@code instant} is null
     */
    @Override
    public double produceEnergy(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Simulation instant must not be null.");
        }
        if (!active) {
            return 0.0;
        }
        double sunlight = networkZone.getSunlight();
        double temperature = networkZone.getTemperature();

        if (temperature >= OVERHEAT_ALERT_THRESHOLD_CELSIUS) {
            networkZone.triggerAlert(
                    "SolarPanel " + id + " overheating warning at " + temperature + " C (" + instant + ")");
        }
        if (sunlight <= 0.0) {
            return 0.0;
        }

        double temperatureFactor = 1.0;
        if (temperature > OPTIMAL_TEMPERATURE_CELSIUS) {
            double derating = (temperature - OPTIMAL_TEMPERATURE_CELSIUS) * TEMPERATURE_DERATING_PER_DEGREE;
            temperatureFactor = Math.max(MIN_TEMPERATURE_FACTOR, 1.0 - derating);
        }

        double rawEnergyKwh = surfaceAreaM2 * efficiency * sunlight * temperatureFactor;
        return Math.min(nominalCapacityKw, rawEnergyKwh);
    }

    /**
     * Returns the currently available peak production capacity in kW ({@code 0.0} when inactive).
     *
     * @return available production capacity in kW
     */
    @Override
    public double getProductionCapacity() {
        return active ? nominalCapacityKw : 0.0;
    }
}
