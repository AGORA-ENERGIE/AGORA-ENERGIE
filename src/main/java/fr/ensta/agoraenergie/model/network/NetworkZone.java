package fr.ensta.agoraenergie.model.network;

import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Represents the shared local electrical distribution network zone of an energy community.
 *
 * <p>A {@code NetworkZone} manages connected {@link CommunityMember} participants, enforces
 * physical transformer transit limits, models distance-based electrical line losses between
 * members, exposes dynamic environmental conditions (solar irradiance, wind speed, ambient
 * temperature) queried by equipment at each simulation step, and records operational and
 * overload alerts.</p>
 */
public class NetworkZone {

    /** Default maximum energy transit capacity per simulation step in kWh. */
    public static final double DEFAULT_MAX_CAPACITY_KWH = 100.0;

    /** Default pairwise distance in kilometers when no explicit link distance is registered. */
    public static final double DEFAULT_DISTANCE_KM = 1.0;

    /** Default linear electrical loss factor per kilometer of line distance (2% per km). */
    public static final double DEFAULT_LOSS_PER_KM = 0.02;

    /** Maximum fraction of transferred energy that can be lost in line impedance (50%). */
    public static final double MAX_LOSS_RATIO = 0.50;

    /** Default ambient temperature in degrees Celsius. */
    public static final double DEFAULT_TEMPERATURE_CELSIUS = 20.0;

    /** Load ratio threshold above which a preventive transformer congestion alert is recorded (85%). */
    public static final double HIGH_LOAD_WARNING_RATIO = 0.85;

    /** Floating-point tolerance for capacity boundary comparisons. */
    private static final double EPSILON = 1e-9;

    /** Unique identifier of this network zone. */
    private final String id;

    /** Maximum allowed energy transit per simulation step in kWh. */
    private final double maxTransitCapacityKwh;

    /** Linear loss factor per kilometer of transmission line. */
    private final double lossFactorPerKm;

    /** Accumulated energy transit allocated in the current simulation step in kWh. */
    private double currentTransitLoadKwh;

    /** Current solar irradiance in kW/m^2. */
    private double sunlight;

    /** Current wind speed in m/s. */
    private double windSpeed;

    /** Current ambient temperature in degrees Celsius. */
    private double temperature;

    /** Chronological list of triggered network, overload, and equipment alerts. */
    private final List<String> alerts;

    /** Connected community members indexed by member ID (UML aggregation 1 to 0..*). */
    private final Map<String, CommunityMember> connectedMembers;

    /** Symmetric pairwise line distances in kilometers indexed by member-ID pair keys. */
    private final Map<String, Double> pairwiseDistancesKm;

    /**
     * Constructs a {@code NetworkZone} with full physical parameters.
     *
     * @param id                    unique non-blank identifier of this network zone
     * @param maxTransitCapacityKwh maximum energy transit capacity per step in kWh ({@code > 0})
     * @param lossFactorPerKm       linear line-loss factor per kilometer in {@code [0.0, 0.5]}
     * @throws IllegalArgumentException if any argument violates physical constraints
     */
    public NetworkZone(String id, double maxTransitCapacityKwh, double lossFactorPerKm) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("NetworkZone id must not be null or blank.");
        }
        if (Double.isNaN(maxTransitCapacityKwh) || Double.isInfinite(maxTransitCapacityKwh)
                || maxTransitCapacityKwh <= 0.0) {
            throw new IllegalArgumentException("Maximum transit capacity must be a finite positive number.");
        }
        if (Double.isNaN(lossFactorPerKm) || Double.isInfinite(lossFactorPerKm)
                || lossFactorPerKm < 0.0 || lossFactorPerKm > MAX_LOSS_RATIO) {
            throw new IllegalArgumentException("Loss factor per km must be within [0.0, " + MAX_LOSS_RATIO + "].");
        }
        this.id = id.trim();
        this.maxTransitCapacityKwh = maxTransitCapacityKwh;
        this.lossFactorPerKm = lossFactorPerKm;
        this.currentTransitLoadKwh = 0.0;
        this.sunlight = 0.0;
        this.windSpeed = 0.0;
        this.temperature = DEFAULT_TEMPERATURE_CELSIUS;
        this.alerts = new ArrayList<>();
        this.connectedMembers = new LinkedHashMap<>();
        this.pairwiseDistancesKm = new HashMap<>();
    }

    /**
     * Constructs a {@code NetworkZone} with default transit capacity
     * ({@value #DEFAULT_MAX_CAPACITY_KWH} kWh) and default line-loss factor
     * ({@value #DEFAULT_LOSS_PER_KM} per km).
     *
     * @param id unique non-blank identifier of this network zone
     * @throws IllegalArgumentException if {@code id} is null or blank
     */
    public NetworkZone(String id) {
        this(id, DEFAULT_MAX_CAPACITY_KWH, DEFAULT_LOSS_PER_KM);
    }

    /**
     * Returns the unique identifier of this network zone.
     *
     * @return zone identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the maximum energy transit capacity per simulation step in kWh.
     *
     * @return maximum transit capacity in kWh
     */
    public double getMaxTransitCapacityKwh() {
        return maxTransitCapacityKwh;
    }

    /**
     * Returns the linear line-loss factor per kilometer.
     *
     * @return line-loss factor per km
     */
    public double getLossFactorPerKm() {
        return lossFactorPerKm;
    }

    /**
     * Returns the accumulated energy transit load during the current simulation step in kWh.
     *
     * @return current transit load in kWh
     */
    public double getCurrentTransitLoadKwh() {
        return currentTransitLoadKwh;
    }

    /**
     * Returns the remaining available transit capacity in the current simulation step in kWh.
     *
     * @return remaining capacity in kWh (never negative)
     */
    public double getRemainingCapacityKwh() {
        return Math.max(0.0, maxTransitCapacityKwh - currentTransitLoadKwh);
    }

    /**
     * Returns the current transformer utilization ratio ({@code currentTransitLoadKwh / maxTransitCapacityKwh}).
     *
     * @return load ratio in {@code [0.0, 1.0]}
     */
    public double getLoadRatio() {
        return currentTransitLoadKwh / maxTransitCapacityKwh;
    }

    /**
     * Returns the current solar irradiance in kW/m^2.
     *
     * @return solar irradiance in kW/m^2
     */
    public double getSunlight() {
        return sunlight;
    }

    /**
     * Returns the current wind speed in m/s.
     *
     * @return wind speed in m/s
     */
    public double getWindSpeed() {
        return windSpeed;
    }

    /**
     * Returns the current ambient temperature in degrees Celsius.
     *
     * @return ambient temperature in degrees Celsius
     */
    public double getTemperature() {
        return temperature;
    }

    /**
     * Updates the dynamic environmental conditions across this network zone.
     *
     * @param sunlight    solar irradiance in kW/m^2 (must be finite and {@code >= 0})
     * @param windSpeed   wind speed in m/s (must be finite and {@code >= 0})
     * @param temperature ambient temperature in degrees Celsius (must be finite)
     * @throws IllegalArgumentException if any value is non-finite or if sunlight/wind speed is negative
     */
    public void updateEnvironment(double sunlight, double windSpeed, double temperature) {
        validateFiniteNonNegative(sunlight, "Sunlight");
        validateFiniteNonNegative(windSpeed, "Wind speed");
        if (Double.isNaN(temperature) || Double.isInfinite(temperature)) {
            throw new IllegalArgumentException("Temperature must be a finite number.");
        }
        this.sunlight = sunlight;
        this.windSpeed = windSpeed;
        this.temperature = temperature;
    }

    /**
     * Connects a {@link CommunityMember} to this network zone.
     *
     * @param member community member to register (non-null, unique ID)
     * @throws IllegalArgumentException if {@code member} is null or already connected
     */
    public void addMember(CommunityMember member) {
        if (member == null) {
            throw new IllegalArgumentException("Community member must not be null.");
        }
        if (connectedMembers.containsKey(member.getId())) {
            throw new IllegalArgumentException(
                    "Member '" + member.getId() + "' is already connected to zone " + id + ".");
        }
        connectedMembers.put(member.getId(), member);
    }

    /**
     * Disconnects a community member from this network zone by ID.
     *
     * @param memberId identifier of the member to remove
     * @return {@code true} if the member was connected and removed, {@code false} otherwise
     */
    public boolean removeMember(String memberId) {
        if (memberId == null) {
            return false;
        }
        return connectedMembers.remove(memberId.trim()) != null;
    }

    /**
     * Checks whether a member with the given ID is connected to this network zone.
     *
     * @param memberId member identifier
     * @return {@code true} if connected, {@code false} otherwise
     */
    public boolean hasMember(String memberId) {
        return memberId != null && connectedMembers.containsKey(memberId.trim());
    }

    /**
     * Returns an unmodifiable list of all community members connected to this network zone.
     *
     * @return unmodifiable list of connected members
     */
    public List<CommunityMember> getMembers() {
        return Collections.unmodifiableList(new ArrayList<>(connectedMembers.values()));
    }

    /**
     * Checks whether the network transformer can accommodate an additional energy transfer
     * during the current simulation step without exceeding {@code maxTransitCapacityKwh}.
     *
     * @param energyKwh candidate energy transfer in kWh (must be finite and {@code >= 0})
     * @return {@code true} if the transfer fits within remaining capacity, {@code false} otherwise
     * @throws IllegalArgumentException if {@code energyKwh} is invalid
     */
    public boolean canAccommodateTransfer(double energyKwh) {
        validateFiniteNonNegative(energyKwh, "Transfer energy");
        return currentTransitLoadKwh + energyKwh <= maxTransitCapacityKwh + EPSILON;
    }

    /**
     * Allocates an energy transit flow on the local network during the current simulation step.
     *
     * <p>If the requested transfer exceeds the remaining transformer capacity, an overload alert
     * is recorded and the transfer is refused.</p>
     *
     * @param energyKwh energy flow to allocate in kWh (must be finite and {@code >= 0})
     * @throws IllegalArgumentException if {@code energyKwh} is invalid
     * @throws IllegalStateException    if allocating {@code energyKwh} would exceed zone capacity
     */
    public void allocateTransit(double energyKwh) {
        validateFiniteNonNegative(energyKwh, "Transfer energy");
        if (!canAccommodateTransfer(energyKwh)) {
            triggerAlert("OVERLOAD in zone " + id + ": requested " + energyKwh
                    + " kWh exceeds remaining capacity of " + getRemainingCapacityKwh() + " kWh");
            // TODO: Replace with GridCapacityException after merging with Irving's exception package.
            throw new IllegalStateException(
                    "Network zone " + id + " capacity exceeded: requested " + energyKwh
                            + " kWh, remaining " + getRemainingCapacityKwh() + " kWh.");
        }
        currentTransitLoadKwh = Math.min(maxTransitCapacityKwh, currentTransitLoadKwh + energyKwh);
        checkHighLoadWarning();
    }

    /**
     * Allocates up to the requested energy flow, renegotiating (capping) the transfer to the
     * remaining transformer capacity if full allocation would cause an overload.
     *
     * @param requestedEnergyKwh requested energy flow in kWh (must be finite and {@code >= 0})
     * @return the energy actually allocated in kWh ({@code <= requestedEnergyKwh})
     * @throws IllegalArgumentException if {@code requestedEnergyKwh} is invalid
     */
    public double allocateTransitOrCap(double requestedEnergyKwh) {
        validateFiniteNonNegative(requestedEnergyKwh, "Requested transfer energy");
        double remaining = getRemainingCapacityKwh();
        if (requestedEnergyKwh > remaining + EPSILON) {
            triggerAlert("RENEGOTIATED in zone " + id + ": requested " + requestedEnergyKwh
                    + " kWh capped to remaining capacity of " + remaining + " kWh");
            currentTransitLoadKwh = maxTransitCapacityKwh;
            checkHighLoadWarning();
            return remaining;
        }
        currentTransitLoadKwh = Math.min(maxTransitCapacityKwh, currentTransitLoadKwh + requestedEnergyKwh);
        checkHighLoadWarning();
        return requestedEnergyKwh;
    }

    /**
     * Resets the accumulated transit load to zero at the beginning of a new simulation step.
     */
    public void resetStepLoad() {
        this.currentTransitLoadKwh = 0.0;
    }

    /**
     * Registers a symmetric physical line distance in kilometers between two member IDs.
     *
     * @param firstMemberId  identifier of the first member (non-blank)
     * @param secondMemberId identifier of the second member (non-blank)
     * @param distanceKm     physical line distance in kilometers (finite and {@code >= 0})
     * @throws IllegalArgumentException if either ID is null/blank or distance is invalid
     */
    public void setDistance(String firstMemberId, String secondMemberId, double distanceKm) {
        String first = validateMemberId(firstMemberId);
        String second = validateMemberId(secondMemberId);
        validateFiniteNonNegative(distanceKm, "Distance");
        if (first.equals(second) && distanceKm > 0.0) {
            throw new IllegalArgumentException("Distance from a member to itself must be zero.");
        }
        pairwiseDistancesKm.put(buildPairKey(first, second), distanceKm);
        pairwiseDistancesKm.put(buildPairKey(second, first), distanceKm);
    }

    /**
     * Registers a symmetric physical line distance in kilometers between two {@link CommunityMember}s.
     *
     * @param firstMember  first endpoint member (non-null)
     * @param secondMember second endpoint member (non-null)
     * @param distanceKm   physical line distance in kilometers (finite and {@code >= 0})
     * @throws IllegalArgumentException if either member is null or distance is invalid
     */
    public void setDistance(CommunityMember firstMember, CommunityMember secondMember, double distanceKm) {
        if (firstMember == null || secondMember == null) {
            throw new IllegalArgumentException("Members must not be null.");
        }
        setDistance(firstMember.getId(), secondMember.getId(), distanceKm);
    }

    /**
     * Returns the physical line distance in kilometers between two member IDs.
     *
     * <p>Returns {@code 0.0} when both IDs are identical. If no explicit link distance was
     * registered, falls back to the absolute difference of feeder positions if both members
     * are connected to this zone, or {@link #DEFAULT_DISTANCE_KM} otherwise.</p>
     *
     * @param firstMemberId  identifier of the first member (non-blank)
     * @param secondMemberId identifier of the second member (non-blank)
     * @return distance in kilometers
     * @throws IllegalArgumentException if either ID is null or blank
     */
    public double getDistance(String firstMemberId, String secondMemberId) {
        String first = validateMemberId(firstMemberId);
        String second = validateMemberId(secondMemberId);
        if (first.equals(second)) {
            return 0.0;
        }
        Double registered = pairwiseDistancesKm.get(buildPairKey(first, second));
        if (registered != null) {
            return registered;
        }
        CommunityMember firstMember = connectedMembers.get(first);
        CommunityMember secondMember = connectedMembers.get(second);
        if (firstMember != null && secondMember != null) {
            return Math.abs(firstMember.getNetworkPositionKm() - secondMember.getNetworkPositionKm());
        }
        return DEFAULT_DISTANCE_KM;
    }

    /**
     * Returns the physical line distance in kilometers between two {@link CommunityMember}s.
     *
     * <p>Uses any explicitly registered pairwise distance first; otherwise computes the
     * distance from their feeder positions ({@code |pos1 - pos2|}).</p>
     *
     * @param firstMember  first endpoint member (non-null)
     * @param secondMember second endpoint member (non-null)
     * @return distance in kilometers
     * @throws IllegalArgumentException if either member is null
     */
    public double getDistance(CommunityMember firstMember, CommunityMember secondMember) {
        if (firstMember == null || secondMember == null) {
            throw new IllegalArgumentException("Members must not be null.");
        }
        if (firstMember.getId().equals(secondMember.getId())) {
            return 0.0;
        }
        Double registered = pairwiseDistancesKm.get(buildPairKey(firstMember.getId(), secondMember.getId()));
        if (registered != null) {
            return registered;
        }
        return Math.abs(firstMember.getNetworkPositionKm() - secondMember.getNetworkPositionKm());
    }

    /**
     * Estimates electrical line losses in kWh for transferring energy over a given distance.
     *
     * <p>Line loss grows linearly with {@code distanceKm * lossFactorPerKm} and is capped at
     * {@link #MAX_LOSS_RATIO} of the transferred energy.</p>
     *
     * @param energyKwh  gross transferred energy in kWh (finite and {@code >= 0})
     * @param distanceKm physical line distance in kilometers (finite and {@code >= 0})
     * @return energy lost during transmission in kWh
     * @throws IllegalArgumentException if energy or distance is invalid
     */
    public double calculateLineLoss(double energyKwh, double distanceKm) {
        validateFiniteNonNegative(energyKwh, "Energy");
        validateFiniteNonNegative(distanceKm, "Distance");
        double lossRatio = Math.min(MAX_LOSS_RATIO, distanceKm * lossFactorPerKm);
        return energyKwh * lossRatio;
    }

    /**
     * Calculates the net energy effectively delivered after subtracting distance-based line losses.
     *
     * @param grossEnergyKwh gross injected energy in kWh (finite and {@code >= 0})
     * @param distanceKm     physical line distance in kilometers (finite and {@code >= 0})
     * @return net delivered energy in kWh
     * @throws IllegalArgumentException if energy or distance is invalid
     */
    public double calculateNetDeliveredEnergy(double grossEnergyKwh, double distanceKm) {
        return grossEnergyKwh - calculateLineLoss(grossEnergyKwh, distanceKm);
    }

    /**
     * Records a new operational, overload, or equipment alert in the zone's alert history.
     *
     * @param message descriptive non-blank alert message
     * @throws IllegalArgumentException if {@code message} is null or blank
     */
    public void triggerAlert(String message) {
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Alert message must not be null or blank.");
        }
        alerts.add(message.trim());
    }

    /**
     * Returns an unmodifiable snapshot of all alerts recorded in this zone.
     *
     * @return unmodifiable list of alert messages
     */
    public List<String> getAlerts() {
        return Collections.unmodifiableList(new ArrayList<>(alerts));
    }

    /**
     * Clears all recorded alerts from this zone.
     */
    public void clearAlerts() {
        alerts.clear();
    }

    private void checkHighLoadWarning() {
        if (getLoadRatio() >= HIGH_LOAD_WARNING_RATIO) {
            triggerAlert("HIGH LOAD WARNING in zone " + id + ": utilization reached "
                    + Math.round(getLoadRatio() * 100.0) + "% ("
                    + currentTransitLoadKwh + "/" + maxTransitCapacityKwh + " kWh)");
        }
    }

    private static void validateFiniteNonNegative(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite non-negative number.");
        }
    }

    private static String validateMemberId(String memberId) {
        if (memberId == null || memberId.trim().isEmpty()) {
            throw new IllegalArgumentException("Member ID must not be null or blank.");
        }
        return memberId.trim();
    }

    private static String buildPairKey(String firstMemberId, String secondMemberId) {
        return firstMemberId + "->" + secondMemberId;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof NetworkZone)) {
            return false;
        }
        NetworkZone other = (NetworkZone) obj;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "NetworkZone{id='" + id + '\''
                + ", members=" + connectedMembers.size()
                + ", load=" + currentTransitLoadKwh + "/" + maxTransitCapacityKwh + " kWh"
                + ", sunlight=" + sunlight
                + ", windSpeed=" + windSpeed
                + ", temperature=" + temperature
                + ", alerts=" + alerts.size() + '}';
    }
}
