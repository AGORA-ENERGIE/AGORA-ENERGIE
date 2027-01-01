package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registre thread-safe des participants connus du marché.
 * <p>
 * Les participants ne sont pas persistés par le marché : ils appartiennent au module Membres,
 * qui doit les (ré)enregistrer à chaque démarrage de l'application.
 */
public final class ParticipantRegistry {

    private final Map<String, MarketParticipant> participants = new ConcurrentHashMap<>();

    /**
     * Enregistre (ou remplace) un participant.
     *
     * @param participant participant
     * @throws IllegalArgumentException si l'identifiant est vide
     */
    public void register(MarketParticipant participant) {
        Objects.requireNonNull(participant, "participant");
        String id = participant.getParticipantId();
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Identifiant de participant obligatoire");
        }
        participants.put(id, participant);
    }

    /**
     * @param participantId identifiant
     * @return {@code true} si le participant était enregistré
     */
    public boolean unregister(String participantId) {
        return participantId != null && participants.remove(participantId) != null;
    }

    /**
     * @param participantId identifiant
     * @return le participant s'il est enregistré
     */
    public Optional<MarketParticipant> find(String participantId) {
        return participantId == null ? Optional.<MarketParticipant>empty()
                : Optional.ofNullable(participants.get(participantId));
    }

    /**
     * @param participantId identifiant
     * @return le participant
     * @throws InvalidOfferException si le participant est inconnu du marché
     */
    public MarketParticipant require(String participantId) throws InvalidOfferException {
        Optional<MarketParticipant> participant = find(participantId);
        if (!participant.isPresent()) {
            throw new InvalidOfferException("Participant inconnu du marché : '" + participantId + "'");
        }
        return participant.get();
    }

    /** @return tous les participants enregistrés (non modifiable) */
    public List<MarketParticipant> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(participants.values()));
    }
}
