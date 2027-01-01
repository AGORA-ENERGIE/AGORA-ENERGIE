package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Disponibilité énergétique en mémoire (démonstration/tests), thread-safe.
 * <p>
 * Chaque participant possède un stock d'énergie disponible ; une réservation retire la quantité
 * du stock disponible, une confirmation la consomme définitivement, une libération la restitue.
 */
public final class InMemoryEnergyAvailabilityProvider implements EnergyAvailabilityProvider {

    private final Map<String, BigDecimal> available = new HashMap<>();
    private final Map<String, Reservation> reservations = new HashMap<>();
    private BigDecimal consumed = BigDecimal.ZERO;

    /**
     * Définit l'énergie disponible d'un participant.
     *
     * @param participantId participant
     * @param quantity      énergie disponible (kWh, &ge; 0)
     */
    public synchronized void setAvailableEnergy(String participantId, BigDecimal quantity) {
        if (quantity == null || quantity.signum() < 0) {
            throw new IllegalArgumentException("Quantité positive ou nulle attendue");
        }
        available.put(participantId, quantity);
    }

    @Override
    public synchronized BigDecimal getAvailableEnergy(String participantId) {
        BigDecimal value = available.get(participantId);
        return value == null ? BigDecimal.ZERO : value;
    }

    @Override
    public synchronized String reserveEnergy(String participantId, BigDecimal quantity)
            throws InsufficientEnergyException {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantité strictement positive attendue");
        }
        BigDecimal current = getAvailableEnergy(participantId);
        if (current.compareTo(quantity) < 0) {
            throw new InsufficientEnergyException(participantId, quantity, current);
        }
        available.put(participantId, current.subtract(quantity));
        String id = "RES-" + UUID.randomUUID();
        reservations.put(id, new Reservation(participantId, quantity));
        return id;
    }

    @Override
    public synchronized void confirmReservation(String reservationId) {
        Reservation r = take(reservationId);
        consumed = consumed.add(r.quantity);
    }

    @Override
    public synchronized void releaseReservation(String reservationId) {
        Reservation r = take(reservationId);
        available.put(r.participantId, getAvailableEnergy(r.participantId).add(r.quantity));
    }

    private Reservation take(String reservationId) {
        Reservation r = reservations.remove(reservationId);
        if (r == null) {
            throw new IllegalArgumentException("Réservation inconnue : " + reservationId);
        }
        return r;
    }

    /** @return le nombre de réservations en cours */
    public synchronized int getPendingReservationCount() {
        return reservations.size();
    }

    /**
     * @param participantId participant
     * @return la quantité actuellement réservée pour ce participant
     */
    public synchronized BigDecimal getReservedEnergy(String participantId) {
        BigDecimal total = BigDecimal.ZERO;
        for (Reservation r : reservations.values()) {
            if (r.participantId.equals(participantId)) {
                total = total.add(r.quantity);
            }
        }
        return total;
    }

    /** @return l'énergie totale consommée par des transactions confirmées */
    public synchronized BigDecimal getConsumedEnergy() {
        return consumed;
    }

    private static final class Reservation {
        private final String participantId;
        private final BigDecimal quantity;

        private Reservation(String participantId, BigDecimal quantity) {
            this.participantId = participantId;
            this.quantity = quantity;
        }
    }
}
