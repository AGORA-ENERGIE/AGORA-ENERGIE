package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WindTurbine}.
 */
@ExtendWith(MockitoExtension.class)
class WindTurbineTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime STEP_TIME = LocalDateTime.of(2026, 11, 5, 16, 0);

    @Mock
    private NetworkZone networkZone;

    private WindTurbine turbine;

    @BeforeEach
    void setUp() {
        // Default thresholds: cut-in 3.0 m/s, rated 12.0 m/s, cut-out 25.0 m/s
        turbine = new WindTurbine("WT-001", "Community Wind Turbine", networkZone, 10.0);
    }

    @Test
    void defaultConstructorShouldInitializeStandardAerodynamicThresholds() {
        assertEquals("WT-001", turbine.getId());
        assertEquals("Community Wind Turbine", turbine.getName());
        assertEquals(10.0, turbine.getRatedPowerKw(), EPSILON);
        assertEquals(10.0, turbine.getProductionCapacity(), EPSILON);
        assertEquals(WindTurbine.DEFAULT_CUT_IN_SPEED_MS, turbine.getCutInSpeedMs(), EPSILON);
        assertEquals(WindTurbine.DEFAULT_RATED_SPEED_MS, turbine.getRatedSpeedMs(), EPSILON);
        assertEquals(WindTurbine.DEFAULT_CUT_OUT_SPEED_MS, turbine.getCutOutSpeedMs(), EPSILON);
    }

    @Test
    void constructorShouldRejectInvalidPowerAndSpeedThresholds() {
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, -5.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, Double.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, 10.0, 0.0, 12.0, 25.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, 10.0, 12.0, 12.0, 25.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, 10.0, 3.0, 25.0, 25.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WindTurbine("WT-1", "Turbine", networkZone, 10.0, 3.0, 12.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void produceEnergyShouldReturnZeroBelowCutInSpeed() {
        when(networkZone.getWindSpeed()).thenReturn(2.9);

        assertEquals(0.0, turbine.produceEnergy(STEP_TIME), EPSILON);
        verify(networkZone, never()).triggerAlert(contains("shutdown"));
    }

    @Test
    void produceEnergyShouldFollowCubicRampBetweenCutInAndRatedSpeed() {
        // Midpoint between 3.0 and 12.0 is 7.5 -> normalized = 0.5 -> 0.5^3 = 0.125 -> 1.25 kWh
        when(networkZone.getWindSpeed()).thenReturn(7.5);

        assertEquals(1.25, turbine.produceEnergy(STEP_TIME), EPSILON);
        verify(networkZone, never()).triggerAlert(contains("shutdown"));
    }

    @Test
    void produceEnergyShouldReturnRatedPowerBetweenRatedAndCutOutSpeed() {
        when(networkZone.getWindSpeed()).thenReturn(15.0);

        assertEquals(10.0, turbine.produceEnergy(STEP_TIME), EPSILON);
        verify(networkZone, never()).triggerAlert(contains("shutdown"));
    }

    @Test
    void produceEnergyShouldShutDownAndTriggerAlertAtOrAboveCutOutSpeed() {
        when(networkZone.getWindSpeed()).thenReturn(25.0);

        assertEquals(0.0, turbine.produceEnergy(STEP_TIME), EPSILON);
        verify(networkZone).triggerAlert(contains("WT-001"));
    }

    @Test
    void inactiveTurbineShouldReturnZeroProductionAndZeroCapacity() {
        turbine.setActive(false);

        assertEquals(0.0, turbine.getProductionCapacity(), EPSILON);
        assertEquals(0.0, turbine.produceEnergy(STEP_TIME), EPSILON);
        assertEquals(10.0, turbine.getRatedPowerKw(), EPSILON);
        verifyNoInteractions(networkZone);
    }

    @Test
    void produceEnergyShouldRejectNullInstant() {
        assertThrows(IllegalArgumentException.class, () -> turbine.produceEnergy(null));
    }
}
