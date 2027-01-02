package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Consumer;
import fr.ensta.agoraenergie.model.interfaces.Producer;
import fr.ensta.agoraenergie.model.interfaces.Storable;
import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Abstract intermediate class for bidirectional equipment capable of consuming, storing, and injecting energy.
 */
public abstract class LoadProductionUnit extends Equipment implements Producer, Consumer, Storable {

    /**
     * Creates a new active bidirectional load-production unit.
     *
     * @param id          unique equipment identifier
     * @param name        human-readable equipment name
     * @param networkZone hosting network zone
     * @throws IllegalArgumentException if any argument is invalid
     */
    protected LoadProductionUnit(String id, String name, NetworkZone networkZone) {
        super(id, name, networkZone);
    }
}
