package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Participant de démonstration/test, avec un solde en mémoire (thread-safe).
 * <p>
 * À remplacer en production par un adaptateur du module Membres (voir la documentation
 * d'intégration) ; utilisable tel quel dans les tests et la démonstration.
 */
public final class InMemoryMarketParticipant implements MarketParticipant {

    private final String participantId;
    private final String displayName;
    private BigDecimal balance;

    /**
     * @param participantId  identifiant
     * @param displayName    nom affiché
     * @param initialBalance solde initial (EUR, &ge; 0)
     */
    public InMemoryMarketParticipant(String participantId, String displayName, BigDecimal initialBalance) {
        this.participantId = Objects.requireNonNull(participantId, "participantId");
        this.displayName = displayName == null ? participantId : displayName;
        if (initialBalance == null || initialBalance.signum() < 0) {
            throw new IllegalArgumentException("Le solde initial doit être positif ou nul");
        }
        this.balance = initialBalance.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public String getParticipantId() {
        return participantId;
    }

    @Override
    public String getDisplayName() {
        return displayName;
    }

    @Override
    public synchronized BigDecimal getBalance() {
        return balance;
    }

    @Override
    public synchronized void debit(BigDecimal amount) throws InsufficientBalanceException {
        requirePositive(amount);
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientBalanceException(participantId, amount, balance);
        }
        balance = balance.subtract(amount);
    }

    @Override
    public synchronized void credit(BigDecimal amount) {
        requirePositive(amount);
        balance = balance.add(amount);
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Le montant doit être strictement positif");
        }
    }

    @Override
    public String toString() {
        return displayName + " (" + participantId + ") solde=" + getBalance() + " EUR";
    }
}
