package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.exception.MarketException;
import fr.ensta.agoraenergie.market.model.Transaction;

import java.util.Objects;
import java.util.Optional;

/**
 * Résultat de l'exécution d'une transaction : instantané de la transaction et, en cas
 * d'échec, l'exception métier qui en est la cause (identifiable par l'appelant).
 */
public final class ExecutionResult {

    private final Transaction transaction;
    private final MarketException failure;

    private ExecutionResult(Transaction transaction, MarketException failure) {
        this.transaction = Objects.requireNonNull(transaction, "transaction");
        this.failure = failure;
    }

    /**
     * @param transaction transaction exécutée
     * @return un résultat de succès
     */
    public static ExecutionResult success(Transaction transaction) {
        return new ExecutionResult(transaction, null);
    }

    /**
     * @param transaction transaction annulée ou rejetée
     * @param failure     cause métier
     * @return un résultat d'échec
     */
    public static ExecutionResult failure(Transaction transaction, MarketException failure) {
        return new ExecutionResult(transaction, Objects.requireNonNull(failure, "failure"));
    }

    /** @return {@code true} si la transaction a été exécutée */
    public boolean isSuccess() {
        return failure == null;
    }

    /** @return l'instantané de la transaction après traitement */
    public Transaction getTransaction() {
        return transaction;
    }

    /** @return la cause de l'échec, vide en cas de succès */
    public Optional<MarketException> getFailure() {
        return Optional.ofNullable(failure);
    }
}
