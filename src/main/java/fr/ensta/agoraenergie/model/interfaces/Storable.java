package fr.ensta.agoraenergie.model.interfaces;

/**
 * Behavioral contract for equipment capable of storing and discharging electrical energy.
 */
public interface Storable {

    /**
     * Stores up to the specified energy quantity.
     *
     * @param quantity candidate input energy in kWh
     * @return energy effectively absorbed in kWh
     */
    double store(double quantity);

    /**
     * Discharges up to the specified energy quantity.
     *
     * @param quantity requested output energy in kWh
     * @return energy effectively delivered in kWh
     */
    double discharge(double quantity);

    /**
     * Returns the current stored energy level.
     *
     * @return stored energy in kWh
     */
    double getStorageLevel();
}
