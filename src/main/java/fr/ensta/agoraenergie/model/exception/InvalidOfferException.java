package fr.ensta.agoraenergie.model.exception;

/**
 * Thrown when an energy offer violates market validation rules.
 */
public class InvalidOfferException extends AgoraEnergieException {

    /**
     * Creates an invalid offer exception with a message.
     *
     * @param message validation failure details
     */
    public InvalidOfferException(String message) {
        super(message);
    }

    /**
     * Creates an invalid offer exception with a message and cause.
     *
     * @param message validation failure details
     * @param cause   root exception
     */
    public InvalidOfferException(String message, Throwable cause) {
        super(message, cause);
    }
}
