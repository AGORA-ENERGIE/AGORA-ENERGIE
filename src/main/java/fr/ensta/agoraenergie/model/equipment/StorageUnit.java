package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Storable;
import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Abstract intermediate class for dedicated energy storage units.
 */
public abstract class StorageUnit extends Equipment implements Storable {

    /**
     * Creates a new active energy storage unit.
     *
     * @param id          unique equipment identifier
     * @param name        human-readable equipment name
     * @param networkZone hosting network zone
     * @throws IllegalArgumentException if any argument is invalid
     */
    protected StorageUnit(String id, String name, NetworkZone networkZone) {
        super(id, name, networkZone);
    }
}
