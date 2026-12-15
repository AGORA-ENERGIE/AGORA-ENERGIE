package fr.ensta.agoraenergie.model.interfaces;

import java.time.LocalDateTime;

/**
 * Behavioral contract for equipment that can be activated, deactivated, and rescheduled.
 */
public interface Controllable {

    /**
     * Enables the equipment for normal operation.
     */
    void activate();

    /**
     * Disables the equipment and halts active operation.
     */
    void deactivate();

    /**
     * Reschedules the next operation instant of the equipment.
     *
     * @param instant new target execution timestamp
     */
    void reschedule(LocalDateTime instant);
}
