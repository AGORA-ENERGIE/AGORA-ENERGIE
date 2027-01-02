package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ElectricVehicleV2G}.
 */
@ExtendWith(MockitoExtension.class)
class ElectricVehicleV2GTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime TIME_10H = LocalDateTime.of(2026, 6, 15, 10, 0);

    @Mock
    private NetworkZone networkZone;

    private ElectricVehicleV2G ev;

    @BeforeEach
    void setUp() {
        // 50 kWh battery, 30 kWh stored (60% SoC), 7 kW charge, 5 kW V2G discharge,
        // reserve 20% (10 kWh), target 80% (40 kWh)
        ev = new ElectricVehicleV2G("EV-001", "Family EV", networkZone, 50.0, 30.0, 7.0, 5.0);
    }

    @Test
    void constructorShouldInitializeDefaultsAndState() {
        assertEquals(50.0, ev.getBatteryCapacityKwh(), EPSILON);
        assertEquals(30.0, ev.getStorageLevel(), EPSILON);
        assertEquals(0.60, ev.getStateOfCharge(), EPSILON);
        assertEquals(7.0, ev.getMaxChargePowerKw(), EPSILON);
        assertEquals(5.0, ev.getMaxDischargePowerKw(), EPSILON);
        assertEquals(ElectricVehicleV2G.DEFAULT_MIN_RESERVE_SOC, ev.getMinReserveSoc(), EPSILON);
        assertEquals(ElectricVehicleV2G.DEFAULT_TARGET_SOC, ev.getTargetSoc(), EPSILON);
        assertEquals(20.0, ev.getAvailableV2gEnergy(), EPSILON);
        assertTrue(ev.isPluggedIn());
        assertTrue(ev.isV2gEnabled());
        assertNull(ev.getScheduledTime());
    }

    @Test
    void constructorShouldRejectInvalidParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 0.0, 0.0, 7.0, 5.0));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, -1.0, 7.0, 5.0));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 55.0, 7.0, 5.0));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 20.0, 0.0, 5.0));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 20.0, 7.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 20.0, 7.0, 5.0, -0.1, 0.8));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 20.0, 7.0, 5.0, 0.6, 0.4));
        assertThrows(IllegalArgumentException.class,
                () -> new ElectricVehicleV2G("E1", "EV", networkZone, 50.0, 20.0, 7.0, 5.0, 0.2, 1.2));
    }

    @Test
    void consumeEnergyShouldChargeTowardTargetAndRespectRescheduling() {
        // Deficit to target (40 - 30 = 10 kWh), capped by maxChargePowerKw = 7 kW
        assertEquals(7.0, ev.getEnergyNeed(), EPSILON);

        // Reschedule to 14:00 -> should not consume at 10:00
        LocalDateTime time14h = TIME_10H.plusHours(4);
        ev.reschedule(time14h);
        assertEquals(time14h, ev.getScheduledTime());
        assertEquals(0.0, ev.consumeEnergy(TIME_10H), EPSILON);

        // At 14:00 -> charges 7 kWh (30 -> 37 kWh)
        assertEquals(7.0, ev.consumeEnergy(time14h), EPSILON);
        assertEquals(37.0, ev.getStorageLevel(), EPSILON);

        // Next hour -> only 3 kWh remaining to reach target 40 kWh
        assertEquals(3.0, ev.consumeEnergy(time14h.plusHours(1)), EPSILON);
        assertEquals(40.0, ev.getStorageLevel(), EPSILON);
        assertEquals(0.0, ev.getEnergyNeed(), EPSILON);
    }

    @Test
    void produceEnergyShouldRespectMobilityReserveAndApplyColdWeatherDerating() {
        when(networkZone.getTemperature()).thenReturn(20.0);
        assertEquals(5.0, ev.getProductionCapacity(), EPSILON);
        assertEquals(5.0, ev.produceEnergy(TIME_10H), EPSILON);
        assertEquals(25.0, ev.getStorageLevel(), EPSILON);

        // Cold weather (-10 C) reduces max injection to 5 * 0.80 = 4.0 kWh and triggers alert
        when(networkZone.getTemperature()).thenReturn(-10.0);
        assertEquals(4.0, ev.produceEnergy(TIME_10H), EPSILON);
        assertEquals(21.0, ev.getStorageLevel(), EPSILON);
        verify(networkZone).triggerAlert(contains("EV-001"));

        // Drain down to reserve (10 kWh = 20% SoC) -> discharge must never go below 10 kWh
        ev.discharge(5.0);
        ev.discharge(5.0);
        assertEquals(1.0, ev.discharge(5.0), EPSILON);
        assertEquals(10.0, ev.getStorageLevel(), EPSILON);
        assertEquals(0.0, ev.getAvailableV2gEnergy(), EPSILON);
        assertEquals(0.0, ev.getProductionCapacity(), EPSILON);
    }

    @Test
    void plugStatusV2gFlagAndControllableStateShouldGateOperations() {
        ev.setV2gEnabled(false);
        assertFalse(ev.isV2gEnabled());
        assertEquals(0.0, ev.getProductionCapacity(), EPSILON);
        assertEquals(0.0, ev.discharge(5.0), EPSILON);
        assertEquals(0.0, ev.produceEnergy(TIME_10H), EPSILON);

        ev.setV2gEnabled(true);
        ev.setPluggedIn(false);
        assertFalse(ev.isPluggedIn());
        assertEquals(0.0, ev.store(5.0), EPSILON);
        assertEquals(0.0, ev.consumeEnergy(TIME_10H), EPSILON);
        assertEquals(0.0, ev.getEnergyNeed(), EPSILON);
        assertEquals(0.0, ev.produceEnergy(TIME_10H), EPSILON);

        ev.setPluggedIn(true);
        ev.deactivate();
        assertFalse(ev.isActive());
        assertEquals(0.0, ev.consumeEnergy(TIME_10H), EPSILON);
        assertEquals(0.0, ev.produceEnergy(TIME_10H), EPSILON);

        ev.activate();
        assertTrue(ev.isActive());
        assertEquals(7.0, ev.getEnergyNeed(), EPSILON);
    }

    @Test
    void invalidInputsShouldThrowIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ev.reschedule(null));
        assertThrows(IllegalArgumentException.class, () -> ev.consumeEnergy(null));
        assertThrows(IllegalArgumentException.class, () -> ev.produceEnergy(null));
        assertThrows(IllegalArgumentException.class, () -> ev.store(-1.0));
        assertThrows(IllegalArgumentException.class, () -> ev.discharge(-1.0));
    }
}
