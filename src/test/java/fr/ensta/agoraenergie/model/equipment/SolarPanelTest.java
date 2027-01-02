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
 * Unit tests for {@link SolarPanel}.
 */
@ExtendWith(MockitoExtension.class)
class SolarPanelTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 6, 21, 12, 0);

    @Mock
    private NetworkZone networkZone;

    private SolarPanel panel;

    @BeforeEach
    void setUp() {
        // 20 m^2 * 0.20 efficiency * 1.0 kW/m^2 = 4.0 kW nominal capacity
        panel = new SolarPanel("SP-001", "Roof Solar Array", networkZone, 20.0, 0.20);
    }

    @Test
    void constructorShouldInitializeFieldsAndNominalCapacity() {
        assertEquals("SP-001", panel.getId());
        assertEquals("Roof Solar Array", panel.getName());
        assertEquals(20.0, panel.getSurfaceAreaM2(), EPSILON);
        assertEquals(0.20, panel.getEfficiency(), EPSILON);
        assertEquals(4.0, panel.getNominalCapacityKw(), EPSILON);
        assertEquals(4.0, panel.getProductionCapacity(), EPSILON);
    }

    @Test
    void constructorShouldRejectInvalidSurfaceOrEfficiency() {
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, 0.0, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, -5.0, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, Double.NaN, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, 10.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, 10.0, -0.1));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, 10.0, 1.01));
        assertThrows(IllegalArgumentException.class,
                () -> new SolarPanel("SP-1", "Panel", networkZone, 10.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void produceEnergyShouldScaleWithSunlightAtOptimalTemperature() {
        when(networkZone.getSunlight()).thenReturn(0.75);
        when(networkZone.getTemperature()).thenReturn(20.0);

        double produced = panel.produceEnergy(NOON);

        // 20 * 0.20 * 0.75 * 1.0 = 3.0 kWh
        assertEquals(3.0, produced, EPSILON);
        verify(networkZone, never()).triggerAlert(contains("overheating"));
    }

    @Test
    void produceEnergyShouldApplyTemperatureDeratingAndTriggerOverheatAlert() {
        when(networkZone.getSunlight()).thenReturn(1.0);
        when(networkZone.getTemperature()).thenReturn(50.0);

        double produced = panel.produceEnergy(NOON);

        // (50 - 25) * 0.004 = 0.10 derating -> factor = 0.90 -> 4.0 * 0.90 = 3.6 kWh
        assertEquals(3.6, produced, EPSILON);
        verify(networkZone).triggerAlert(contains("SP-001"));
    }

    @Test
    void produceEnergyShouldClampTemperatureFactorAtMinimumFloor() {
        when(networkZone.getSunlight()).thenReturn(1.0);
        when(networkZone.getTemperature()).thenReturn(200.0);

        double produced = panel.produceEnergy(NOON);

        assertEquals(4.0 * SolarPanel.MIN_TEMPERATURE_FACTOR, produced, EPSILON);
        verify(networkZone).triggerAlert(contains("overheating"));
    }

    @Test
    void produceEnergyShouldCapOutputAtNominalCapacityUnderHighIrradiance() {
        when(networkZone.getSunlight()).thenReturn(1.3);
        when(networkZone.getTemperature()).thenReturn(25.0);

        assertEquals(4.0, panel.produceEnergy(NOON), EPSILON);
    }

    @Test
    void produceEnergyShouldReturnZeroWhenSunlightIsZeroOrNegative() {
        when(networkZone.getSunlight()).thenReturn(0.0);
        when(networkZone.getTemperature()).thenReturn(15.0);

        assertEquals(0.0, panel.produceEnergy(NOON), EPSILON);
    }

    @Test
    void inactivePanelShouldProduceZeroAndReportZeroAvailableCapacity() {
        panel.setActive(false);

        assertEquals(0.0, panel.getProductionCapacity(), EPSILON);
        assertEquals(0.0, panel.produceEnergy(NOON), EPSILON);
        assertEquals(4.0, panel.getNominalCapacityKw(), EPSILON);
        verifyNoInteractions(networkZone);
    }

    @Test
    void produceEnergyShouldRejectNullInstant() {
        assertThrows(IllegalArgumentException.class, () -> panel.produceEnergy(null));
    }
}
