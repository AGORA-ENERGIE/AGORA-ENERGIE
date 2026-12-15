package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Producer;
import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Abstract intermediate class for dedicated energy generation units.
 */
public abstract class ProductionUnit extends Equipment implements Producer {

    /**
     * Creates a new active energy production unit.
     *
     * @param id          unique equipment identifier
     * @param name        human-readable equipment name
     * @param networkZone hosting network zone
     * @throws IllegalArgumentException if any argument is invalid
     */
    protected ProductionUnit(String id, String name, NetworkZone networkZone) {
        super(id, name, networkZone);
    }
}
