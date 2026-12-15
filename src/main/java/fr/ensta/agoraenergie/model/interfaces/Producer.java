package fr.ensta.agoraenergie.model.interfaces;

import java.time.LocalDateTime;

/**
 * Behavioral contract for entities capable of producing electrical energy.
 */
public interface Producer {

    /**
     * Computes and produces electrical energy for the simulation step at the given instant.
     *
     * @param instant simulation timestamp
     * @return produced energy in kWh
     */
    double produceEnergy(LocalDateTime instant);

    /**
     * Returns the nominal or maximum available production capacity.
     *
     * @return production capacity in kW
     */
    double getProductionCapacity();
}
