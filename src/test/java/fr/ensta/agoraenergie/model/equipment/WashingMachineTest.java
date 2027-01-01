package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link WashingMachine}.
 */
@ExtendWith(MockitoExtension.class)
class WashingMachineTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDateTime STEP_TIME = LocalDateTime.of(2026, 6, 12, 14, 0);

    @Mock
    private NetworkZone networkZone;

    @Test
    void defaultConstructorShouldUseEcoProgramAndScalePower() {
        WashingMachine wm = new WashingMachine("WM-001", "Laundry", networkZone, 2.0, 0.20);

        assertEquals(WashingMachine.WashProgram.ECO, wm.getProgram());
        assertEquals(3, wm.getCycleDurationHours());
        assertEquals(1.5, wm.getEnergyNeed(), EPSILON);
        assertEquals(1.5, wm.consumeEnergy(STEP_TIME), EPSILON);
        assertEquals(2, wm.getRemainingCycleHours());
    }

    @Test
    void switchingProgramsShouldUpdateDurationAndStepPower() {
        WashingMachine wm = new WashingMachine(
                "WM-002", "Laundry Pro", networkZone, 2.0, 0.20, WashingMachine.WashProgram.STANDARD);
        assertEquals(2.0, wm.consumeEnergy(STEP_TIME), EPSILON);
        assertEquals(1, wm.getRemainingCycleHours());

        wm.setProgram(WashingMachine.WashProgram.INTENSIVE);
        assertEquals(WashingMachine.WashProgram.INTENSIVE, wm.getProgram());
        assertEquals(2, wm.getCycleDurationHours());
        assertEquals(2, wm.getRemainingCycleHours());
        assertEquals(2.5, wm.consumeEnergy(STEP_TIME.plusHours(1)), EPSILON);
    }

    @Test
    void nullProgramShouldBeRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new WashingMachine("WM-1", "WM", networkZone, 2.0, 0.20, null));
        WashingMachine wm = new WashingMachine("WM-1", "WM", networkZone, 2.0, 0.20);
        assertThrows(IllegalArgumentException.class, () -> wm.setProgram(null));
    }
}
