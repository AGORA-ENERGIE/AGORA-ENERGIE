package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Programmable domestic washing machine whose power consumption and cycle length depend
 * on the selected {@link WashProgram}.
 */
public class WashingMachine extends ProgrammableAppliance {

    /**
     * Predefined wash programs controlling power multiplier and cycle duration.
     */
    public enum WashProgram {
        /** Energy-saving low-temperature cycle (75% nominal power, 3 hours). */
        ECO(0.75, 3),

        /** Balanced standard daily cycle (100% nominal power, 2 hours). */
        STANDARD(1.00, 2),

        /** High-temperature intensive cycle (125% nominal power, 2 hours). */
        INTENSIVE(1.25, 2);

        private final double powerMultiplier;
        private final int durationHours;

        WashProgram(double powerMultiplier, int durationHours) {
            this.powerMultiplier = powerMultiplier;
            this.durationHours = durationHours;
        }

        /**
         * Returns the power multiplier applied to nominal power for this wash program.
         *
         * @return power multiplier
         */
        public double getPowerMultiplier() {
            return powerMultiplier;
        }

        /**
         * Returns the standard duration in hours for this wash program.
         *
         * @return cycle duration in hours
         */
        public int getDurationHours() {
            return durationHours;
        }
    }

    /** Currently selected wash program. */
    private WashProgram program;

    /**
     * Constructs a new {@code WashingMachine} configured with the specified wash program.
     *
     * @param id                          unique equipment identifier
     * @param name                        human-readable equipment name
     * @param networkZone                 hosting network zone
     * @param nominalPowerKw              nominal power draw in kW ({@code > 0})
     * @param maxAcceptablePriceEurPerKwh price ceiling in EUR/kWh ({@code >= 0})
     * @param program                     selected wash program (non-null)
     * @throws IllegalArgumentException if any argument is invalid
     */
    public WashingMachine(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalPowerKw,
            double maxAcceptablePriceEurPerKwh,
            WashProgram program) {
        super(id, name, networkZone, nominalPowerKw, maxAcceptablePriceEurPerKwh,
                requireNonNullProgram(program).getDurationHours());
        this.program = program;
    }

    /**
     * Constructs a new {@code WashingMachine} using the {@link WashProgram#ECO} program by default.
     *
     * @param id                          unique equipment identifier
     * @param name                        human-readable equipment name
     * @param networkZone                 hosting network zone
     * @param nominalPowerKw              nominal power draw in kW ({@code > 0})
     * @param maxAcceptablePriceEurPerKwh price ceiling in EUR/kWh ({@code >= 0})
     * @throws IllegalArgumentException if any argument is invalid
     */
    public WashingMachine(
            String id,
            String name,
            NetworkZone networkZone,
            double nominalPowerKw,
            double maxAcceptablePriceEurPerKwh) {
        this(id, name, networkZone, nominalPowerKw, maxAcceptablePriceEurPerKwh, WashProgram.ECO);
    }

    /**
     * Returns the currently selected wash program.
     *
     * @return current wash program
     */
    public WashProgram getProgram() {
        return program;
    }

    /**
     * Selects a new wash program and updates the cycle duration and remaining cycle hours.
     *
     * @param program new wash program (non-null)
     * @throws IllegalArgumentException if {@code program} is null
     */
    public void setProgram(WashProgram program) {
        this.program = requireNonNullProgram(program);
        this.cycleDurationHours = program.getDurationHours();
        this.remainingCycleHours = program.getDurationHours();
    }

    @Override
    protected double computeStepPowerKw() {
        return nominalPowerKw * program.getPowerMultiplier();
    }

    private static WashProgram requireNonNullProgram(WashProgram program) {
        if (program == null) {
            throw new IllegalArgumentException("Wash program must not be null.");
        }
        return program;
    }
}
