package fr.ensta.agoraenergie.model.exception;

/**
 * Root business exception for domain errors in the AGORA-ENERGIE simulation.
 */
public class AgoraEnergieException extends Exception {

    /**
     * Creates a domain exception with a descriptive message.
     *
     * @param message explanation of the business failure
     */
    public AgoraEnergieException(String message) {
        super(message);
    }

    /**
     * Creates a domain exception wrapping an underlying cause.
     *
     * @param message explanation of the business failure
     * @param cause   root exception
     */
    public AgoraEnergieException(String message, Throwable cause) {
        super(message, cause);
    }
}
