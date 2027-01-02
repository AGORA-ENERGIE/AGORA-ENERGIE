package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Controllable;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;

/**
 * Controllable electrical appliance capable of deferring its operating cycle to lower-price
 * time slots according to a maximum acceptable electricity price threshold.
 */
public class ProgrammableAppliance extends LoadUnit implements Controllable {

    /** Nominal electrical power consumption while running in kW. */
    protected final double nominalPowerKw;

    /** Maximum market unit price in EUR/kWh acceptable to run without deferral. */
    protected final double maxAcceptablePriceEurPerKwh;

    /** Total duration of one complete operating cycle in simulation hours. */
    protected int cycleDurationHours;

    /** Remaining hours in the current operating cycle. */
    protected int remainingCycleHours;

    /** Optional earliest timestamp when the cycle is scheduled to run. */
    protected LocalDateTime scheduledStart;

    /**
     * Constructs a new {@code ProgrammableAppliance}.
     *
     * @param id                          unique equipment identifier
     * @param name                        human-readable equipment name
     * @param networkZone                 hosting network zone
     * @param nominalPowerKw              nominal power draw in kW ({@code > 0})
     * @param maxAcceptablePriceEurPerKwh price ceiling in EUR/kWh above which execution is deferred ({@code >= 0})
     * @param cycleDurationHours          cycle duration in hours ({@code >= 1})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public ProgrammableAppliance(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalPowerKw,
            double maxAcceptablePriceEurPerKwh,
            int cycleDurationHours) {
        super(id, name, networkZone);
        if (Double.isNaN(nominalPowerKw) || Double.isInfinite(nominalPowerKw) || nominalPowerKw <= 0.0) {
            throw new IllegalArgumentException("Nominal power must be a finite positive number.");
        }
        if (Double.isNaN(maxAcceptablePriceEurPerKwh) || Double.isInfinite(maxAcceptablePriceEurPerKwh)
                || maxAcceptablePriceEurPerKwh < 0.0) {
            throw new IllegalArgumentException("Max acceptable price must be a finite non-negative number.");
        }
        if (cycleDurationHours < 1) {
            throw new IllegalArgumentException("Cycle duration must be at least 1 hour.");
        }
        this.nominalPowerKw = nominalPowerKw;
        this.maxAcceptablePriceEurPerKwh = maxAcceptablePriceEurPerKwh;
        this.cycleDurationHours = cycleDurationHours;
        this.remainingCycleHours = cycleDurationHours;
        this.scheduledStart = null;
    }

    @Override
    public void activate() {
        this.active = true;
    }

    @Override
    public void deactivate() {
        this.active = false;
    }

    /**
     * Reschedules the appliance to begin or resume its cycle at the specified timestamp.
     *
     * @param instant new target execution timestamp (non-null)
     * @throws IllegalArgumentException if {@code instant} is null
     */
    @Override
    public void reschedule(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Scheduled instant must not be null.");
        }
        this.scheduledStart = instant;
        if (this.remainingCycleHours == 0) {
            this.remainingCycleHours = this.cycleDurationHours;
        }
    }

    /**
     * Resets the operating cycle back to its full duration.
     */
    public void resetCycle() {
        this.remainingCycleHours = this.cycleDurationHours;
    }

    /**
     * Checks whether the appliance should defer operation given the current market unit price.
     *
     * @param currentMarketPriceEurPerKwh current market price in EUR/kWh (finite and {@code >= 0})
     * @return {@code true} if the current price exceeds {@code maxAcceptablePriceEurPerKwh}
     * @throws IllegalArgumentException if the price is negative or non-finite
     */
    public boolean shouldDefer(double currentMarketPriceEurPerKwh) {
        if (Double.isNaN(currentMarketPriceEurPerKwh) || Double.isInfinite(currentMarketPriceEurPerKwh)
                || currentMarketPriceEurPerKwh < 0.0) {
            throw new IllegalArgumentException("Market price must be a finite non-negative number.");
        }
        return currentMarketPriceEurPerKwh > maxAcceptablePriceEurPerKwh;
    }

    /**
     * Defers the appliance to {@code nextSlot} when the current market price exceeds the
     * appliance's price ceiling.
     *
     * @param currentMarketPriceEurPerKwh current market price in EUR/kWh
     * @param nextSlot                    next candidate timestamp (non-null if deferred)
     * @return {@code true} if the appliance was deferred, {@code false} otherwise
     */
    public boolean deferIfExpensive(double currentMarketPriceEurPerKwh, LocalDateTime nextSlot) {
        if (shouldDefer(currentMarketPriceEurPerKwh)) {
            reschedule(nextSlot);
            return true;
        }
        return false;
    }

    /**
     * Indicates whether this appliance is ready to run at the specified simulation timestamp.
     *
     * @param instant simulation timestamp (non-null)
     * @return {@code true} if active, cycle not finished, and not before {@code scheduledStart}
     */
    public boolean isScheduledToRunAt(LocalDateTime instant) {
        if (instant == null) {
            throw new IllegalArgumentException("Simulation instant must not be null.");
        }
        return active
                && remainingCycleHours > 0
                && (scheduledStart == null || !instant.isBefore(scheduledStart));
    }

    /**
     * Executes one hour of the appliance cycle if eligible at {@code instant}.
     *
     * @param instant simulation timestamp (non-null)
     * @return energy consumed during this step in kWh
     * @throws IllegalArgumentException if {@code instant} is null
     */
    @Override
    public double consumeEnergy(LocalDateTime instant) {
        if (!isScheduledToRunAt(instant)) {
            return 0.0;
        }
        double consumed = computeStepPowerKw();
        remainingCycleHours--;
        onStepConsumed(consumed, instant);
        return consumed;
    }

    @Override
    public double getEnergyNeed() {
        return (active && remainingCycleHours > 0) ? computeStepPowerKw() : 0.0;
    }

    /**
     * Computes the power draw in kW for the current step. Subclasses may override this hook
     * to adapt power consumption to operating modes or environmental factors.
     *
     * @return power draw in kW for one hour
     */
    protected double computeStepPowerKw() {
        return nominalPowerKw;
    }

    /**
     * Lifecycle hook invoked after each active consumption step. Subclasses may override this
     * method to update internal physical state (e.g., water temperature).
     *
     * @param consumedKwh energy consumed during the step in kWh
     * @param instant     simulation timestamp
     */
    protected void onStepConsumed(double consumedKwh, LocalDateTime instant) {
        // default no-op for generic programmable appliances
    }

    /**
     * Returns the nominal power rating in kW.
     *
     * @return nominal power in kW
     */
    public double getNominalPowerKw() {
        return nominalPowerKw;
    }

    /**
     * Returns the maximum acceptable electricity unit price in EUR/kWh.
     *
     * @return price ceiling in EUR/kWh
     */
    public double getMaxAcceptablePriceEurPerKwh() {
        return maxAcceptablePriceEurPerKwh;
    }

    /**
     * Returns the full operating cycle duration in hours.
     *
     * @return cycle duration in hours
     */
    public int getCycleDurationHours() {
        return cycleDurationHours;
    }

    /**
     * Returns the remaining hours in the current cycle.
     *
     * @return remaining hours
     */
    public int getRemainingCycleHours() {
        return remainingCycleHours;
    }

    /**
     * Returns the scheduled start timestamp, or {@code null} if immediately eligible.
     *
     * @return scheduled start timestamp or {@code null}
     */
    public LocalDateTime getScheduledStart() {
        return scheduledStart;
    }
}
