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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link WaterHeater}.
 */
@ExtendWith(MockitoExtension.class)
class WaterHeaterTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime STEP_TIME = LocalDateTime.of(2026, 1, 15, 3, 0);

    @Mock
    private NetworkZone networkZone;

    private WaterHeater heater;

    @BeforeEach
    void setUp() {
        // 2.0 kW nominal, 200 L tank, starting at 30 C targeting 60 C
        heater = new WaterHeater("WH-001", "Main Water Heater", networkZone,
                2.0, 0.16, 4, 200.0, 30.0, 60.0);
    }

    @Test
    void constructorShouldInitializeFieldsAndRejectInvalidValues() {
        assertEquals(200.0, heater.getTankCapacityLiters(), EPSILON);
        assertEquals(30.0, heater.getCurrentWaterTempC(), EPSILON);
        assertEquals(60.0, heater.getTargetWaterTempC(), EPSILON);

        assertThrows(IllegalArgumentException.class,
                () -> new WaterHeater("W1", "WH", networkZone, 2.0, 0.16, 2, 0.0, 30.0, 55.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WaterHeater("W1", "WH", networkZone, 2.0, 0.16, 2, 200.0, -5.0, 55.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WaterHeater("W1", "WH", networkZone, 2.0, 0.16, 2, 200.0, 100.0, 55.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WaterHeater("W1", "WH", networkZone, 2.0, 0.16, 2, 200.0, 30.0, 25.0));
        assertThrows(IllegalArgumentException.class,
                () -> new WaterHeater("W1", "WH", networkZone, 2.0, 0.16, 2, 200.0, 30.0, 90.0));
    }

    @Test
    void heatingShouldWarmTankAndStopOnceTargetTemperatureIsReached() {
        when(networkZone.getTemperature()).thenReturn(20.0);

        // Energy needed to heat 200 L by 30 C = 200 * 30 / 860 = 6.976744 kWh
        double step1 = heater.consumeEnergy(STEP_TIME);
        assertEquals(2.0, step1, EPSILON);
        assertTrue(heater.getCurrentWaterTempC() > 38.0);

        heater.consumeEnergy(STEP_TIME.plusHours(1));
        heater.consumeEnergy(STEP_TIME.plusHours(2));
        double step4 = heater.consumeEnergy(STEP_TIME.plusHours(3));
        assertTrue(step4 > 0.0 && step4 < 2.0);
        assertEquals(60.0, heater.getCurrentWaterTempC(), 1e-4);

        // Cooling down restarts heating cycle
        heater.coolDown(15.0);
        assertEquals(45.0, heater.getCurrentWaterTempC(), 1e-4);
        assertEquals(4, heater.getRemainingCycleHours());
        assertTrue(heater.getEnergyNeed() > 0.0);
    }

    @Test
    void coldAmbientTemperatureShouldBoostPowerAndEmitFrostAlert() {
        when(networkZone.getTemperature()).thenReturn(-10.0);

        // 30 degrees below 20 C -> 30% extra, capped at MAX_COLD_BOOST_MULTIPLIER (1.25) -> 2.5 kW
        double consumed = heater.consumeEnergy(STEP_TIME);
        assertEquals(2.5, consumed, EPSILON);
        verify(networkZone).triggerAlert(contains("WH-001"));
    }

    @Test
    void coolDownShouldValidateNegativeInputAndAlreadyHotTankShouldNeedZeroEnergy() {
        WaterHeater alreadyHot = new WaterHeater(
                "WH-HOT", "Hot Tank", networkZone, 2.0, 0.16, 2, 100.0, 60.0, 60.0);
        assertEquals(0.0, alreadyHot.getEnergyNeed(), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> heater.coolDown(-2.0));
        assertThrows(IllegalArgumentException.class, () -> heater.coolDown(Double.NaN));
    }
}
