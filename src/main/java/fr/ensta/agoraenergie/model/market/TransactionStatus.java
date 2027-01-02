package fr.ensta.agoraenergie.model.market;

/**
 * Lifecycle status of a peer-to-peer energy transaction.
 */
public enum TransactionStatus {
    /**
     * Transaction has been matched/proposed and awaits validation.
     */
    PROPOSED,

    /**
     * Transaction has been accepted by both parties.
     */
    ACCEPTED,

    /**
     * Transaction has been settled financially and physically executed.
     */
    EXECUTED,

    /**
     * Transaction was cancelled before execution.
     */
    CANCELLED,

    /**
     * Transaction was rejected due to local grid capacity constraints.
     */
    REJECTED_NETWORK
}
