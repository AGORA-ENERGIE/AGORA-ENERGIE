package fr.ensta.agoraenergie.model.interfaces;

import java.time.LocalDateTime;

/**
 * Behavioral contract for entities that consume electrical energy.
 */
public interface Consumer {

    /**
     * Computes and consumes electrical energy for the simulation step at the given instant.
     *
     * @param instant simulation timestamp
     * @return consumed energy in kWh
     */
    double consumeEnergy(LocalDateTime instant);

    /**
     * Returns the current energy demand of this consumer.
     *
     * @return requested energy in kWh
     */
    double getEnergyNeed();
}
