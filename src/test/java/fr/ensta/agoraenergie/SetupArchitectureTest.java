package fr.ensta.agoraenergie;

import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Smoke tests validating Java 21 compilation, Mockito integration, and base stub contracts.
 */
@ExtendWith(MockitoExtension.class)
class SetupArchitectureTest {

    @Mock
    private NetworkZone mockedZone;

    @Test
    @DisplayName("should support Java 21 records, Mockito mocks, and Equipment base lifecycle")
    void shouldSupportJava21AndBaseStubs() {
        // verify java 21 record syntax compiles and runs cleanly
        record EnvSnapshot(double sunlight, double windSpeed, double temperature) {
        }
        EnvSnapshot snapshot = new EnvSnapshot(0.85, 6.5, 22.0);
        when(mockedZone.getSunlight()).thenReturn(snapshot.sunlight());

        DummyEquipment equipment = new DummyEquipment("eq-1", "Test Equipment", mockedZone);

        assertEquals("eq-1", equipment.getId());
        assertEquals("Test Equipment", equipment.getName());
        assertTrue(equipment.isActive());
        assertEquals(0.85, equipment.getNetworkZone().getSunlight(), 1e-6);

        equipment.setActive(false);
        assertFalse(equipment.isActive());
        verify(mockedZone).getSunlight();
    }

    @Test
    @DisplayName("should enforce defensive validation on NetworkZone and Equipment constructors")
    void shouldRejectInvalidConstructorArguments() {
        NetworkZone realZone = new NetworkZone("zone-a");
        realZone.updateEnvironment(0.5, 4.0, 18.0);
        realZone.triggerAlert("test alert");

        assertEquals("zone-a", realZone.getId());
        assertEquals(1, realZone.getAlerts().size());
        assertThrows(IllegalArgumentException.class, () -> new NetworkZone(" "));
        assertThrows(IllegalArgumentException.class, () -> new DummyEquipment("", "Valid", realZone));
        assertThrows(IllegalArgumentException.class, () -> new DummyEquipment("id-1", null, realZone));
        assertThrows(IllegalArgumentException.class, () -> new DummyEquipment("id-1", "Valid", null));
    }

    private static final class DummyEquipment extends Equipment {

        private DummyEquipment(String id, String name, NetworkZone networkZone) {
            super(id, name, networkZone);
        }
    }
}
