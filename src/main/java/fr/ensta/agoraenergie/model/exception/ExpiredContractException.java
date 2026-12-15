package fr.ensta.agoraenergie.model.exception;

/**
 * Thrown when a member attempts to trade energy under an expired contract.
 */
public class ExpiredContractException extends AgoraEnergieException {

    /**
     * Creates an expired contract exception with a message.
     *
     * @param message contract expiration details
     */
    public ExpiredContractException(String message) {
        super(message);
    }

    /**
     * Creates an expired contract exception with a message and cause.
     *
     * @param message contract expiration details
     * @param cause   root exception
     */
    public ExpiredContractException(String message, Throwable cause) {
        super(message, cause);
    }
}
