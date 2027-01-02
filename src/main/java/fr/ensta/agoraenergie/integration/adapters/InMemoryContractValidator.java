package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.ContractValidator;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Validation de contrats en mémoire (démonstration/tests), thread-safe.
 * <p>
 * Chaque participant peut avoir une date de fin de contrat. Les participants sans contrat
 * déclaré sont acceptés ou refusés selon la politique choisie à la construction.
 */
public final class InMemoryContractValidator implements ContractValidator {

    private final Map<String, Instant> contractEnds = new HashMap<>();
    private final boolean acceptUnknownParticipants;

    /**
     * @param acceptUnknownParticipants {@code true} pour accepter les participants sans contrat déclaré
     */
    public InMemoryContractValidator(boolean acceptUnknownParticipants) {
        this.acceptUnknownParticipants = acceptUnknownParticipants;
    }

    /** @return un validateur acceptant tout participant sans contrat déclaré */
    public static InMemoryContractValidator permissive() {
        return new InMemoryContractValidator(true);
    }

    /**
     * @param participantId participant
     * @param validUntil    fin de validité (exclue)
     */
    public synchronized void setContract(String participantId, Instant validUntil) {
        contractEnds.put(participantId, validUntil);
    }

    /**
     * @param participantId participant dont le contrat est supprimé
     */
    public synchronized void removeContract(String participantId) {
        contractEnds.remove(participantId);
    }

    @Override
    public synchronized boolean hasValidContract(String participantId, Instant at) {
        Instant end = contractEnds.get(participantId);
        if (end == null) {
            return acceptUnknownParticipants && !contractEnds.containsKey(participantId);
        }
        return at.isBefore(end);
    }
}
