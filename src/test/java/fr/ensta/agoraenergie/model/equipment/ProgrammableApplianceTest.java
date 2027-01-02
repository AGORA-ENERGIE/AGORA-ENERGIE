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

/**
 * Unit tests for {@link ProgrammableAppliance}.
 */
@ExtendWith(MockitoExtension.class)
class ProgrammableApplianceTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime START_TIME = LocalDateTime.of(2026, 6, 10, 9, 0);

    @Mock
    private NetworkZone networkZone;

    private ProgrammableAppliance appliance;

    @BeforeEach
    void setUp() {
        appliance = new ProgrammableAppliance("APP-001", "Dishwasher", networkZone, 1.5, 0.18, 2);
    }

    @Test
    void constructorShouldInitializeFieldsAndRejectInvalidArguments() {
        assertEquals(1.5, appliance.getNominalPowerKw(), EPSILON);
        assertEquals(0.18, appliance.getMaxAcceptablePriceEurPerKwh(), EPSILON);
        assertEquals(2, appliance.getCycleDurationHours());
        assertEquals(2, appliance.getRemainingCycleHours());
        assertNull(appliance.getScheduledStart());

        assertThrows(IllegalArgumentException.class,
                () -> new ProgrammableAppliance("A1", "App", networkZone, 0.0, 0.18, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new ProgrammableAppliance("A1", "App", networkZone, 1.5, -0.05, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new ProgrammableAppliance("A1", "App", networkZone, 1.5, 0.18, 0));
    }

    @Test
    void priceDeferralShouldRescheduleWhenMarketPriceExceedsCeiling() {
        LocalDateTime later = START_TIME.plusHours(3);

        assertFalse(appliance.shouldDefer(0.18));
        assertFalse(appliance.deferIfExpensive(0.15, later));
        assertNull(appliance.getScheduledStart());

        assertTrue(appliance.shouldDefer(0.22));
        assertTrue(appliance.deferIfExpensive(0.22, later));
        assertEquals(later, appliance.getScheduledStart());
        assertFalse(appliance.isScheduledToRunAt(START_TIME));
        assertTrue(appliance.isScheduledToRunAt(later));

        assertThrows(IllegalArgumentException.class, () -> appliance.shouldDefer(-0.01));
        assertThrows(IllegalArgumentException.class, () -> appliance.shouldDefer(Double.NaN));
    }

    @Test
    void consumeEnergyShouldRunCycleAndStopAfterCompletionUntilRescheduledOrReset() {
        assertEquals(1.5, appliance.getEnergyNeed(), EPSILON);
        assertEquals(1.5, appliance.consumeEnergy(START_TIME), EPSILON);
        assertEquals(1, appliance.getRemainingCycleHours());
        assertEquals(1.5, appliance.consumeEnergy(START_TIME.plusHours(1)), EPSILON);
        assertEquals(0, appliance.getRemainingCycleHours());
        assertEquals(0.0, appliance.getEnergyNeed(), EPSILON);
        assertEquals(0.0, appliance.consumeEnergy(START_TIME.plusHours(2)), EPSILON);

        // Rescheduling after completion restores cycle hours
        LocalDateTime nextDay = START_TIME.plusDays(1);
        appliance.reschedule(nextDay);
        assertEquals(2, appliance.getRemainingCycleHours());
        assertEquals(1.5, appliance.consumeEnergy(nextDay), EPSILON);

        appliance.resetCycle();
        assertEquals(2, appliance.getRemainingCycleHours());
    }

    @Test
    void activateDeactivateAndNullValidationShouldBehaveCorrectly() {
        appliance.deactivate();
        assertFalse(appliance.isActive());
        assertEquals(0.0, appliance.getEnergyNeed(), EPSILON);
        assertEquals(0.0, appliance.consumeEnergy(START_TIME), EPSILON);

        appliance.activate();
        assertTrue(appliance.isActive());
        assertEquals(1.5, appliance.getEnergyNeed(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> appliance.reschedule(null));
        assertThrows(IllegalArgumentException.class, () -> appliance.isScheduledToRunAt(null));
        assertThrows(IllegalArgumentException.class, () -> appliance.consumeEnergy(null));
    }
}
