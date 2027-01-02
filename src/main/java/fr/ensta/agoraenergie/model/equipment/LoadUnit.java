package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Consumer;
import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Abstract intermediate class for electrical consumption loads.
 */
public abstract class LoadUnit extends Equipment implements Consumer {

    /**
     * Creates a new active electrical load unit.
     *
     * @param id          unique equipment identifier
     * @param name        human-readable equipment name
     * @param networkZone hosting network zone
     * @throws IllegalArgumentException if any argument is invalid
     */
    protected LoadUnit(String id, String name, NetworkZone networkZone) {
        super(id, name, networkZone);
    }
}
