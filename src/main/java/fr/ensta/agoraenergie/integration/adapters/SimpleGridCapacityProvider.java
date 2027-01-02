package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;

/**
 * Réseau simplifié (démonstration/tests), thread-safe.
 * <ul>
 *     <li>capacité de transit maximale par transfert (kWh) ;</li>
 *     <li>taux de pertes proportionnel ({@code pertes = quantité × taux}) ;</li>
 *     <li>liste de liaisons bloquées (vendeur → acheteur).</li>
 * </ul>
 */
public final class SimpleGridCapacityProvider implements GridCapacityProvider {

    private BigDecimal maxTransferCapacity;
    private BigDecimal lossRate;
    private final Set<String> blockedLinks = new HashSet<>();
    private BigDecimal transferredEnergy = BigDecimal.ZERO;

    /**
     * @param maxTransferCapacity capacité maximale par transfert (kWh)
     * @param lossRate            taux de pertes dans [0, 1[
     */
    public SimpleGridCapacityProvider(BigDecimal maxTransferCapacity, BigDecimal lossRate) {
        setMaxTransferCapacity(maxTransferCapacity);
        setLossRate(lossRate);
    }

    /** @return un réseau sans contrainte pratique (1 000 000 kWh, 0 % de pertes) */
    public static SimpleGridCapacityProvider unlimited() {
        return new SimpleGridCapacityProvider(new BigDecimal("1000000"), BigDecimal.ZERO);
    }

    /**
     * @param capacity nouvelle capacité maximale (kWh, &ge; 0)
     */
    public synchronized void setMaxTransferCapacity(BigDecimal capacity) {
        if (capacity == null || capacity.signum() < 0) {
            throw new IllegalArgumentException("Capacité positive ou nulle attendue");
        }
        this.maxTransferCapacity = capacity;
    }

    /**
     * @param rate nouveau taux de pertes dans [0, 1[
     */
    public synchronized void setLossRate(BigDecimal rate) {
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("Taux de pertes dans [0, 1[ attendu");
        }
        this.lossRate = rate;
    }

    /**
     * @param fromId vendeur
     * @param toId   acheteur
     */
    public synchronized void blockLink(String fromId, String toId) {
        blockedLinks.add(fromId + "->" + toId);
    }

    /**
     * @param fromId vendeur
     * @param toId   acheteur
     */
    public synchronized void unblockLink(String fromId, String toId) {
        blockedLinks.remove(fromId + "->" + toId);
    }

    @Override
    public synchronized BigDecimal getAvailableTransitCapacity(String fromParticipantId, String toParticipantId) {
        return blockedLinks.contains(fromParticipantId + "->" + toParticipantId) ? BigDecimal.ZERO : maxTransferCapacity;
    }

    @Override
    public synchronized boolean canTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        return !blockedLinks.contains(fromParticipantId + "->" + toParticipantId);
    }

    @Override
    public synchronized BigDecimal computeLosses(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        return quantity.multiply(lossRate).setScale(3, RoundingMode.HALF_UP);
    }

    @Override
    public synchronized void recordTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        transferredEnergy = transferredEnergy.add(quantity);
    }

    /** @return l'énergie totale transférée */
    public synchronized BigDecimal getTransferredEnergy() {
        return transferredEnergy;
    }
}
