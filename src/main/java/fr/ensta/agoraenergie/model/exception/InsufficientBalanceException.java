package fr.ensta.agoraenergie.model.exception;

/**
 * Thrown when a buyer lacks sufficient financial balance to settle an energy transaction.
 */
public class InsufficientBalanceException extends AgoraEnergieException {

    /**
     * Creates an insufficient balance exception with a message.
     *
     * @param message balance failure details
     */
    public InsufficientBalanceException(String message) {
        super(message);
    }

    /**
     * Creates an insufficient balance exception with a message and cause.
     *
     * @param message balance failure details
     * @param cause   root exception
     */
    public InsufficientBalanceException(String message, Throwable cause) {
        super(message, cause);
    }
}
