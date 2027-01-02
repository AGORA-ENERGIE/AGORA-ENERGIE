package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Thread-safe hexagonal adapter bridging a domain {@link NetworkZone} to the
 * {@link GridCapacityProvider} port consumed by the energy market engine.
 *
 * <p>Delegates transit capacity checks, distance-based line-loss computation, and
 * step-load allocation directly to the real {@link NetworkZone} physical model.</p>
 */
public final class NetworkZoneAdapter implements GridCapacityProvider {

    /** Shared local electrical distribution network zone. */
    private final NetworkZone networkZone;

    /**
     * Creates a grid capacity adapter backed by the specified {@link NetworkZone}.
     *
     * @param networkZone local network zone (non-null)
     * @throws NullPointerException if {@code networkZone} is null
     */
    public NetworkZoneAdapter(NetworkZone networkZone) {
        this.networkZone = Objects.requireNonNull(networkZone, "NetworkZone must not be null.");
    }

    @Override
    public BigDecimal getAvailableTransitCapacity(String fromParticipantId, String toParticipantId) {
        synchronized (networkZone) {
            return BigDecimal.valueOf(networkZone.getRemainingCapacityKwh())
                    .setScale(3, RoundingMode.HALF_UP);
        }
    }

    @Override
    public boolean canTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        if (fromParticipantId == null || toParticipantId == null
                || quantity == null || quantity.signum() <= 0) {
            return false;
        }
        synchronized (networkZone) {
            return networkZone.canAccommodateTransfer(quantity.doubleValue());
        }
    }

    @Override
    public BigDecimal computeLosses(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        Objects.requireNonNull(fromParticipantId, "fromParticipantId must not be null.");
        Objects.requireNonNull(toParticipantId, "toParticipantId must not be null.");
        Objects.requireNonNull(quantity, "quantity must not be null.");
        synchronized (networkZone) {
            double distanceKm = networkZone.getDistance(fromParticipantId, toParticipantId);
            double lossesKwh = networkZone.calculateLineLoss(quantity.doubleValue(), distanceKm);
            return BigDecimal.valueOf(lossesKwh).setScale(3, RoundingMode.HALF_UP);
        }
    }

    @Override
    public void recordTransfer(String fromParticipantId, String toParticipantId, BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            return;
        }
        synchronized (networkZone) {
            networkZone.allocateTransit(quantity.doubleValue());
        }
    }
}
