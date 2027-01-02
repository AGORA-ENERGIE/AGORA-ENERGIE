package fr.ensta.agoraenergie.model.network;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link NetworkZone}.
 */
class NetworkZoneTest {

    private static final double EPSILON = 1e-6;

    private NetworkZone zone;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-NORTH", 100.0, 0.02);
    }

    @Test
    void constructorsShouldInitializeDefaultsAndCustomParameters() {
        NetworkZone defaultZone = new NetworkZone("  ZONE-DEF  ");

        assertEquals("ZONE-DEF", defaultZone.getId());
        assertEquals(NetworkZone.DEFAULT_MAX_CAPACITY_KWH, defaultZone.getMaxTransitCapacityKwh(), EPSILON);
        assertEquals(NetworkZone.DEFAULT_LOSS_PER_KM, defaultZone.getLossFactorPerKm(), EPSILON);
        assertEquals(0.0, defaultZone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(NetworkZone.DEFAULT_MAX_CAPACITY_KWH, defaultZone.getRemainingCapacityKwh(), EPSILON);
        assertEquals(0.0, defaultZone.getLoadRatio(), EPSILON);
        assertEquals(0.0, defaultZone.getSunlight(), EPSILON);
        assertEquals(0.0, defaultZone.getWindSpeed(), EPSILON);
        assertEquals(NetworkZone.DEFAULT_TEMPERATURE_CELSIUS, defaultZone.getTemperature(), EPSILON);
        assertTrue(defaultZone.getAlerts().isEmpty());
    }

    @Test
    void constructorShouldRejectInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone(null));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("   "));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", 0.0, 0.02));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", -10.0, 0.02));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", Double.NaN, 0.02));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", 50.0, -0.01));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", 50.0, 0.51));
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone("Z1", 50.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void updateEnvironmentShouldStoreValidFactorsAndRejectInvalidValues() {
        zone.updateEnvironment(0.85, 7.5, -5.0);

        assertEquals(0.85, zone.getSunlight(), EPSILON);
        assertEquals(7.5, zone.getWindSpeed(), EPSILON);
        assertEquals(-5.0, zone.getTemperature(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> zone.updateEnvironment(-0.1, 5.0, 20.0));
        assertThrows(IllegalArgumentException.class, () -> zone.updateEnvironment(0.5, -1.0, 20.0));
        assertThrows(IllegalArgumentException.class, () -> zone.updateEnvironment(Double.NaN, 5.0, 20.0));
        assertThrows(IllegalArgumentException.class, () -> zone.updateEnvironment(0.5, 5.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void allocateTransitShouldTrackLoadWarnAtHighUtilizationAndRejectOverload() {
        assertTrue(zone.canAccommodateTransfer(60.0));
        zone.allocateTransit(60.0);
        assertEquals(60.0, zone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(40.0, zone.getRemainingCapacityKwh(), EPSILON);
        assertEquals(0.60, zone.getLoadRatio(), EPSILON);
        assertTrue(zone.getAlerts().isEmpty());

        // Reaching 90% triggers preventive high-load warning
        zone.allocateTransit(30.0);
        assertEquals(90.0, zone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(1, zone.getAlerts().size());
        assertTrue(zone.getAlerts().get(0).contains("HIGH LOAD WARNING"));

        // Exceeding remaining 10 kWh refuses transfer and records overload alert
        assertFalse(zone.canAccommodateTransfer(15.0));
        assertThrows(IllegalStateException.class, () -> zone.allocateTransit(15.0));
        assertEquals(90.0, zone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(2, zone.getAlerts().size());
        assertTrue(zone.getAlerts().get(1).contains("OVERLOAD"));

        zone.resetStepLoad();
        assertEquals(0.0, zone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(100.0, zone.getRemainingCapacityKwh(), EPSILON);
    }

    @Test
    void allocateTransitOrCapShouldRenegotiateWhenRequestExceedsRemainingCapacity() {
        double firstAllocated = zone.allocateTransitOrCap(70.0);
        assertEquals(70.0, firstAllocated, EPSILON);
        assertTrue(zone.getAlerts().isEmpty());

        double cappedAllocated = zone.allocateTransitOrCap(50.0);
        assertEquals(30.0, cappedAllocated, EPSILON);
        assertEquals(100.0, zone.getCurrentTransitLoadKwh(), EPSILON);
        assertEquals(0.0, zone.getRemainingCapacityKwh(), EPSILON);
        assertTrue(zone.getAlerts().stream().anyMatch(msg -> msg.contains("RENEGOTIATED")));

        assertThrows(IllegalArgumentException.class, () -> zone.allocateTransitOrCap(-1.0));
        assertThrows(IllegalArgumentException.class, () -> zone.allocateTransit(-5.0));
        assertThrows(IllegalArgumentException.class, () -> zone.canAccommodateTransfer(Double.NaN));
    }

    @Test
    void distancesShouldBeSymmetricHandleSelfAndDefaultValues() {
        assertEquals(0.0, zone.getDistance("M1", "M1"), EPSILON);
        assertEquals(NetworkZone.DEFAULT_DISTANCE_KM, zone.getDistance("M1", "M2"), EPSILON);

        zone.setDistance("M1", "M2", 3.5);
        assertEquals(3.5, zone.getDistance("M1", "M2"), EPSILON);
        assertEquals(3.5, zone.getDistance("M2", "M1"), EPSILON);

        zone.setDistance("M1", "M1", 0.0);
        assertEquals(0.0, zone.getDistance("M1", "M1"), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> zone.setDistance(null, "M2", 1.0));
        assertThrows(IllegalArgumentException.class, () -> zone.setDistance("M1", " ", 1.0));
        assertThrows(IllegalArgumentException.class, () -> zone.setDistance("M1", "M2", -2.0));
        assertThrows(IllegalArgumentException.class, () -> zone.setDistance("M1", "M1", 1.5));
        assertThrows(IllegalArgumentException.class, () -> zone.getDistance(null, "M2"));
    }

    @Test
    void lineLossesAndNetDeliveredEnergyShouldRespectLinearModelAndCap() {
        // 50 kWh over 5 km at 2%/km -> 10% loss = 5 kWh lost, 45 kWh delivered
        assertEquals(5.0, zone.calculateLineLoss(50.0, 5.0), EPSILON);
        assertEquals(45.0, zone.calculateNetDeliveredEnergy(50.0, 5.0), EPSILON);

        // Very long distance (100 km) should be capped at MAX_LOSS_RATIO (50%)
        assertEquals(25.0, zone.calculateLineLoss(50.0, 100.0), EPSILON);
        assertEquals(25.0, zone.calculateNetDeliveredEnergy(50.0, 100.0), EPSILON);

        // Zero distance or zero energy
        assertEquals(0.0, zone.calculateLineLoss(50.0, 0.0), EPSILON);
        assertEquals(0.0, zone.calculateLineLoss(0.0, 5.0), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> zone.calculateLineLoss(-1.0, 2.0));
        assertThrows(IllegalArgumentException.class, () -> zone.calculateLineLoss(10.0, -0.5));
    }

    @Test
    void alertsShouldBeEncapsulatedAndClearable() {
        zone.triggerAlert("  Transformer maintenance scheduled  ");
        List<String> snapshot = zone.getAlerts();
        assertEquals(1, snapshot.size());
        assertEquals("Transformer maintenance scheduled", snapshot.get(0));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("Injected"));

        zone.clearAlerts();
        assertTrue(zone.getAlerts().isEmpty());

        assertThrows(IllegalArgumentException.class, () -> zone.triggerAlert(null));
        assertThrows(IllegalArgumentException.class, () -> zone.triggerAlert("   "));
    }

    @Test
    void equalsHashCodeAndToStringShouldUseZoneId() {
        NetworkZone sameId = new NetworkZone("ZONE-NORTH", 200.0, 0.05);
        NetworkZone otherId = new NetworkZone("ZONE-SOUTH");

        assertEquals(zone, zone);
        assertEquals(zone, sameId);
        assertEquals(zone.hashCode(), sameId.hashCode());
        assertNotEquals(zone, otherId);
        assertNotEquals(zone, null);
        assertNotEquals(zone, "ZONE-NORTH");

        String text = zone.toString();
        assertTrue(text.contains("ZONE-NORTH"));
        assertTrue(text.contains("100.0"));
    }
}
