package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;

/**
 * Abstract root class for all physical energy equipment connected to a network zone.
 */
public abstract class Equipment {

    /**
     * Unique equipment identifier.
     */
    protected final String id;

    /**
     * Human-readable equipment label.
     */
    protected final String name;

    /**
     * Flag indicating whether this equipment is currently enabled.
     */
    protected boolean active;

    /**
     * Reference to the hosting network zone for environmental queries and alert emission.
     */
    protected final NetworkZone networkZone;

    /**
     * Creates a new active equipment attached to a network zone.
     *
     * @param id          unique equipment identifier
     * @param name        human-readable equipment name
     * @param networkZone hosting network zone
     * @throws IllegalArgumentException if id or name is null/blank, or if networkZone is null
     */
    protected Equipment(String id, String name, NetworkZone networkZone) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Equipment id must not be null or blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Equipment name must not be null or blank");
        }
        if (networkZone == null) {
            throw new IllegalArgumentException("Equipment networkZone must not be null");
        }
        this.id = id;
        this.name = name;
        this.networkZone = networkZone;
        this.active = true;
    }

    /**
     * Returns the unique identifier of this equipment.
     *
     * @return equipment identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the human-readable name of this equipment.
     *
     * @return equipment name
     */
    public String getName() {
        return name;
    }

    /**
     * Indicates whether this equipment is currently active.
     *
     * @return {@code true} if active, {@code false} otherwise
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Updates the active operational state of this equipment.
     *
     * @param active {@code true} to enable operation, {@code false} to disable
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * Returns the network zone to which this equipment is connected.
     *
     * @return hosting network zone
     */
    public NetworkZone getNetworkZone() {
        return networkZone;
    }
}
