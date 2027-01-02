package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;

/**
 * Wind turbine production unit implementing a simplified aerodynamic power curve driven
 * by the wind speed observed in the hosting {@link NetworkZone}.
 *
 * <p>Operational regimes:</p>
 * <ul>
 *   <li>Below {@code cutInSpeedMs}: insufficient wind torque, output is {@code 0.0} kWh.</li>
 *   <li>Between {@code cutInSpeedMs} and {@code ratedSpeedMs}: output grows cubically with
 *       normalized wind speed up to {@code ratedPowerKw}.</li>
 *   <li>Between {@code ratedSpeedMs} and {@code cutOutSpeedMs}: constant rated output
 *       equal to {@code ratedPowerKw}.</li>
 *   <li>At or above {@code cutOutSpeedMs}: safety brake shuts down generation ({@code 0.0} kWh)
 *       and emits a storm alert to the {@link NetworkZone}.</li>
 * </ul>
 */
public class WindTurbine extends ProductionUnit {

    /** Default minimum wind speed required to start electricity generation (m/s). */
    public static final double DEFAULT_CUT_IN_SPEED_MS = 3.0;

    /** Default wind speed at which rated power is reached (m/s). */
    public static final double DEFAULT_RATED_SPEED_MS = 12.0;

    /** Default maximum safe operating wind speed before storm shutdown (m/s). */
    public static final double DEFAULT_CUT_OUT_SPEED_MS = 25.0;

    /** Nominal rated electrical power output in kW. */
    private final double ratedPowerKw;

    /** Minimum wind speed in m/s required to generate energy. */
    private final double cutInSpeedMs;

    /** Wind speed in m/s at which the turbine reaches its rated power. */
    private final double ratedSpeedMs;

    /** Maximum safe wind speed in m/s before automatic safety shutdown. */
    private final double cutOutSpeedMs;

    /**
     * Creates a new wind turbine with custom aerodynamic speed thresholds.
     *
     * @param id            unique equipment identifier
     * @param name          human-readable equipment name
     * @param networkZone   hosting network zone providing wind speed data
     * @param ratedPowerKw  nominal rated power in kW (must be {@code > 0})
     * @param cutInSpeedMs  cut-in wind speed in m/s (must be {@code > 0})
     * @param ratedSpeedMs  rated wind speed in m/s (must be {@code > cutInSpeedMs})
     * @param cutOutSpeedMs cut-out storm shutdown wind speed in m/s (must be {@code > ratedSpeedMs})
     * @throws IllegalArgumentException if any parameter violates physical constraints
     */
    public WindTurbine(
            String id,
            String name,
            NetworkZone networkZone,
            double ratedPowerKw,
            double cutInSpeedMs,
            double ratedSpeedMs,
            double cutOutSpeedMs) {
        super(id, name, networkZone);
        validatePositiveFinite(ratedPowerKw, "Rated power");
        validatePositiveFinite(cutInSpeedMs, "Cut-in wind speed");
        validatePositiveFinite(ratedSpeedMs, "Rated wind speed");
        validatePositiveFinite(cutOutSpeedMs, "Cut-out wind speed");
        if (ratedSpeedMs <= cutInSpeedMs) {
            throw new IllegalArgumentException("Rated wind speed must be greater than cut-in wind speed.");
        }
        if (cutOutSpeedMs <= ratedSpeedMs) {
            throw new IllegalArgumentException("Cut-out wind speed must be greater than rated wind speed.");
        }
        this.ratedPowerKw = ratedPowerKw;
        this.cutInSpeedMs = cutInSpeedMs;
        this.ratedSpeedMs = ratedSpeedMs;
        this.cutOutSpeedMs = cutOutSpeedMs;
    }

    /**
     * Creates a new wind turbine using standard aerodynamic thresholds
     * (cut-in {@value #DEFAULT_CUT_IN_SPEED_MS} m/s, rated {@value #DEFAULT_RATED_SPEED_MS} m/s,
     * cut-out {@value #DEFAULT_CUT_OUT_SPEED_MS} m/s).
     *
     * @param id           unique equipment identifier
     * @param name         human-readable equipment name
     * @param networkZone  hosting network zone providing wind speed data
     * @param ratedPowerKw nominal rated power in kW (must be {@code > 0})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public WindTurbine(String id, String name, NetworkZone networkZone, double ratedPowerKw) {
        this(id, name, networkZone, ratedPowerKw,
                DEFAULT_CUT_IN_SPEED_MS, DEFAULT_RATED_SPEED_MS, DEFAULT_CUT_OUT_SPEED_MS);
    }

    /**
     * Returns the nominal rated power output in kW.
     *
     * @return rated power in kW
     */
    public double getRatedPowerKw() {
        return ratedPowerKw;
    }

    /**
     * Returns the cut-in wind speed threshold in m/s.
     *
     * @return cut-in speed in m/s
     */
    public double getCutInSpeedMs() {
        return cutInSpeedMs;
    }

    /**
     * Returns the rated wind speed threshold in m/s.
     *
     * @return rated speed in m/s
     */
    public double getRatedSpeedMs() {
        return ratedSpeedMs;
    }

    /**
     * Returns the storm cut-out wind speed threshold in m/s.
     *
     * @return cut-out speed in m/s
     */
    public double getCutOutSpeedMs() {
        return cutOutSpeedMs;
    }

    /**
     * Computes energy produced during a one-hour simulation step at the given instant based on
     * the wind speed queried from the hosting {@link NetworkZone}.
     *
     * @param instant simulation timestamp (non-null)
     * @return produced electrical energy in kWh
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
        double windSpeed = networkZone.getWindSpeed();
        if (windSpeed < cutInSpeedMs) {
            return 0.0;
        }
        if (windSpeed >= cutOutSpeedMs) {
            networkZone.triggerAlert(
                    "WindTurbine " + id + " safety shutdown at wind speed " + windSpeed
                            + " m/s (cut-out: " + cutOutSpeedMs + " m/s, " + instant + ")");
            return 0.0;
        }
        if (windSpeed >= ratedSpeedMs) {
            return ratedPowerKw;
        }
        double normalizedSpeed = (windSpeed - cutInSpeedMs) / (ratedSpeedMs - cutInSpeedMs);
        return ratedPowerKw * Math.pow(normalizedSpeed, 3);
    }

    /**
     * Returns the currently available peak production capacity in kW ({@code 0.0} when inactive).
     *
     * @return available production capacity in kW
     */
    @Override
    public double getProductionCapacity() {
        return active ? ratedPowerKw : 0.0;
    }

    private static void validatePositiveFinite(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite positive number.");
        }
    }
}
