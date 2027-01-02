package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link HomeBattery}.
 */
@ExtendWith(MockitoExtension.class)
class HomeBatteryTest {

    private static final double EPSILON = 1e-6;

    @Mock
    private NetworkZone networkZone;

    private HomeBattery battery;

    @BeforeEach
    void setUp() {
        // 10 kWh nominal, 5 kWh initial, 4 kW max power, 90% efficiency, 0.001 degradation/cycle
        battery = new HomeBattery("BAT-001", "Garage Battery", networkZone, 10.0, 5.0, 4.0, 0.90, 0.001);
    }

    @Test
    void constructorsShouldInitializeFieldsProperly() {
        HomeBattery defaultBat = new HomeBattery("BAT-DEF", "Default", networkZone, 12.0, 3.0, 5.0);
        assertEquals(12.0, defaultBat.getNominalCapacityKwh(), EPSILON);
        assertEquals(12.0, defaultBat.getCurrentCapacityKwh(), EPSILON);
        assertEquals(3.0, defaultBat.getStorageLevel(), EPSILON);
        assertEquals(9.0, defaultBat.getRemainingCapacityKwh(), EPSILON);
        assertEquals(5.0, defaultBat.getMaxPowerKw(), EPSILON);
        assertEquals(HomeBattery.DEFAULT_EFFICIENCY, defaultBat.getEfficiency(), EPSILON);
        assertEquals(HomeBattery.DEFAULT_DEGRADATION_RATE_PER_CYCLE, defaultBat.getDegradationRatePerCycle(), EPSILON);
        assertEquals(0.25, defaultBat.getStateOfCharge(), EPSILON);
        assertEquals(1.0, defaultBat.getStateOfHealth(), EPSILON);
        assertEquals(0.0, defaultBat.getCycleCount(), EPSILON);
    }

    @Test
    void constructorShouldRejectInvalidArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 0.0, 0.0, 3.0));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, -1.0, 3.0));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 11.0, 3.0));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 5.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 5.0, 3.0, 0.0, 0.001));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 5.0, 3.0, 1.05, 0.001));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 5.0, 3.0, 0.90, -0.01));
        assertThrows(IllegalArgumentException.class,
                () -> new HomeBattery("B1", "Bat", networkZone, 10.0, 5.0, 3.0, 0.90, 0.2));
    }

    @Test
    void storeShouldRespectMaxPowerEfficiencyAndCapacityHeadroom() {
        // Request 6 kWh -> capped at maxPower 4 kW -> stored = 4 * 0.90 = 3.6 kWh -> level = 8.6 kWh
        double absorbed = battery.store(6.0);
        assertEquals(4.0, absorbed, EPSILON);
        assertEquals(8.6, battery.getStorageLevel(), EPSILON);
        assertTrue(battery.getCycleCount() > 0.0);

        // Next store should be capped by remaining headroom (~1.4 kWh / 0.90)
        double secondAbsorbed = battery.store(4.0);
        assertTrue(secondAbsorbed > 0.0 && secondAbsorbed < 2.0);
        assertEquals(battery.getCurrentCapacityKwh(), battery.getStorageLevel(), 1e-4);
    }

    @Test
    void dischargeShouldRespectMaxPowerEfficiencyAndAvailableEnergy() {
        // Request 3.6 kWh -> within maxPower 4 kW -> draws 3.6 / 0.90 = 4.0 kWh -> level = 1.0 kWh
        double delivered = battery.discharge(3.6);
        assertEquals(3.6, delivered, EPSILON);
        assertEquals(1.0, battery.getStorageLevel(), EPSILON);

        // Request 5.0 kWh -> only 1.0 * 0.90 = 0.9 kWh deliverable -> battery empty
        double remaining = battery.discharge(5.0);
        assertEquals(0.9, remaining, EPSILON);
        assertEquals(0.0, battery.getStorageLevel(), EPSILON);

        // Empty battery discharges 0
        assertEquals(0.0, battery.discharge(2.0), EPSILON);
    }

    @Test
    void inactiveOrZeroOperationsShouldReturnZeroAndValidateNegativeInput() {
        assertEquals(0.0, battery.store(0.0), EPSILON);
        assertEquals(0.0, battery.discharge(0.0), EPSILON);

        battery.setActive(false);
        assertEquals(0.0, battery.store(3.0), EPSILON);
        assertEquals(0.0, battery.discharge(3.0), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> battery.store(-1.0));
        assertThrows(IllegalArgumentException.class, () -> battery.discharge(-1.0));
        assertThrows(IllegalArgumentException.class, () -> battery.store(Double.NaN));
    }

    @Test
    void repeatedCyclesShouldDegradeCapacityFloorAtMinHealthAndEmitSingleAlert() {
        HomeBattery aging = new HomeBattery("BAT-OLD", "Aging", networkZone, 10.0, 0.0, 10.0, 1.0, 0.10);

        // Each full charge+discharge = 1.0 cycle -> 10% health loss per cycle
        for (int i = 0; i < 6; i++) {
            aging.store(10.0);
            aging.discharge(10.0);
        }

        assertEquals(HomeBattery.MIN_HEALTH_RATIO, aging.getStateOfHealth(), EPSILON);
        assertEquals(6.0, aging.getCurrentCapacityKwh(), EPSILON);
        // Alert emitted exactly once when SoH crosses below 80%
        verify(networkZone, times(1)).triggerAlert(contains("BAT-OLD"));
    }
}
