package fr.ensta.agoraenergie.model.network;

import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Local stub representing the electrical distribution zone, environmental conditions, and grid alerts.
 */
public class NetworkZone {

    /**
     * Default pairwise distance in kilometers when no explicit link distance is registered.
     */
    private static final double DEFAULT_DISTANCE_KM = 1.0;

    /**
     * Default linear loss factor per kilometer of line distance.
     */
    private static final double DEFAULT_LOSS_PER_KM = 0.02;

    /**
     * Maximum fraction of transferred energy lost in line impedance.
     */
    private static final double MAX_LOSS_RATIO = 0.50;

    /**
     * Default ambient temperature in degrees Celsius.
     */
    private static final double DEFAULT_TEMPERATURE_CELSIUS = 20.0;

    /**
     * Unique identifier of this network zone.
     */
    private final String id;

    /**
     * Current solar irradiance in kW/m^2.
     */
    private double sunlight;

    /**
     * Current wind speed in m/s.
     */
    private double windSpeed;

    /**
     * Current ambient temperature in degrees Celsius.
     */
    private double temperature;

    /**
     * Chronological list of triggered network and equipment alerts.
     */
    private final List<String> alerts;

    /**
     * Symmetric pairwise distance table indexed by composite member keys.
     */
    private final Map<String, Double> pairwiseDistancesKm;

    /**
     * Creates a network zone with default ambient conditions.
     *
     * @param id unique zone identifier
     * @throws IllegalArgumentException if id is null or blank
     */
    public NetworkZone(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("NetworkZone id must not be null or blank");
        }
        this.id = id;
        this.sunlight = 0.0;
        this.windSpeed = 0.0;
        this.temperature = DEFAULT_TEMPERATURE_CELSIUS;
        this.alerts = new ArrayList<>();
        this.pairwiseDistancesKm = new HashMap<>();
    }

    /**
     * Returns the identifier of this network zone.
     *
     * @return zone identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the current solar irradiance.
     *
     * @return irradiance in kW/m^2
     */
    public double getSunlight() {
        return sunlight;
    }

    /**
     * Returns the current wind speed.
     *
     * @return wind speed in m/s
     */
    public double getWindSpeed() {
        return windSpeed;
    }

    /**
     * Returns the current ambient temperature.
     *
     * @return ambient temperature in degrees Celsius
     */
    public double getTemperature() {
        return temperature;
    }

    /**
     * Updates the environmental conditions observed across this network zone.
     *
     * @param sunlight    solar irradiance in kW/m^2
     * @param windSpeed   wind speed in m/s
     * @param temperature ambient temperature in degrees Celsius
     */
    public void updateEnvironment(double sunlight, double windSpeed, double temperature) {
        this.sunlight = sunlight;
        this.windSpeed = windSpeed;
        this.temperature = temperature;
    }

    /**
     * Registers the physical line distance between two community members.
     *
     * @param firstMember  first endpoint member
     * @param secondMember second endpoint member
     * @param distanceKm   line distance in kilometers (must be non-negative)
     * @throws IllegalArgumentException if either member is null or distance is negative
     */
    public void setDistance(CommunityMember firstMember, CommunityMember secondMember, double distanceKm) {
        if (firstMember == null || secondMember == null) {
            throw new IllegalArgumentException("Members must not be null");
        }
        if (distanceKm < 0.0) {
            throw new IllegalArgumentException("Distance must be non-negative");
        }
        // store both directions to guarantee symmetric distance queries
        pairwiseDistancesKm.put(buildPairKey(firstMember, secondMember), distanceKm);
        pairwiseDistancesKm.put(buildPairKey(secondMember, firstMember), distanceKm);
    }

    /**
     * Returns the physical distance between two community members.
     *
     * @param firstMember  first endpoint member
     * @param secondMember second endpoint member
     * @return distance in kilometers
     * @throws IllegalArgumentException if either member is null
     */
    public double getDistance(CommunityMember firstMember, CommunityMember secondMember) {
        if (firstMember == null || secondMember == null) {
            throw new IllegalArgumentException("Members must not be null");
        }
        if (firstMember.getId().equals(secondMember.getId())) {
            return 0.0;
        }
        return pairwiseDistancesKm.getOrDefault(buildPairKey(firstMember, secondMember), DEFAULT_DISTANCE_KM);
    }

    /**
     * Estimates electrical line losses for an energy transfer over a given distance.
     *
     * @param energy   transferred energy in kWh
     * @param distance line distance in kilometers
     * @return energy lost in kWh
     * @throws IllegalArgumentException if energy or distance is negative
     */
    public double calculateLineLoss(double energy, double distance) {
        if (energy < 0.0 || distance < 0.0) {
            throw new IllegalArgumentException("Energy and distance must be non-negative");
        }
        double lossRatio = Math.min(MAX_LOSS_RATIO, distance * DEFAULT_LOSS_PER_KM);
        return energy * lossRatio;
    }

    /**
     * Records a new operational or safety alert in the network zone history.
     *
     * @param message descriptive alert message
     * @throws IllegalArgumentException if message is null or blank
     */
    public void triggerAlert(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Alert message must not be null or blank");
        }
        alerts.add(message);
    }

    /**
     * Returns an immutable snapshot of all alerts recorded in this zone.
     *
     * @return unmodifiable list of alert messages
     */
    public List<String> getAlerts() {
        return List.copyOf(alerts);
    }

    /**
     * Clears all recorded alerts from this zone.
     */
    public void clearAlerts() {
        alerts.clear();
    }

    private String buildPairKey(CommunityMember firstMember, CommunityMember secondMember) {
        return firstMember.getId() + "->" + secondMember.getId();
    }
}
