package fr.ensta.agoraenergie.model.exception;

/**
 * Thrown when a local network transfer exceeds the maximum physical capacity of the grid zone.
 */
public class GridCapacityException extends AgoraEnergieException {

    /**
     * Creates a grid capacity exception with a message.
     *
     * @param message grid overload details
     */
    public GridCapacityException(String message) {
        super(message);
    }

    /**
     * Creates a grid capacity exception with a message and cause.
     *
     * @param message grid overload details
     * @param cause   root exception
     */
    public GridCapacityException(String message, Throwable cause) {
        super(message, cause);
    }
}
