package fr.ensta.agoraenergie.model.equipment;

import fr.ensta.agoraenergie.model.interfaces.Consumer;
import fr.ensta.agoraenergie.model.interfaces.Producer;
import fr.ensta.agoraenergie.model.interfaces.Storable;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link Equipment} and its four abstract subclasses, using small test subclasses.
 */
class EquipmentAbstractionsTest {

    private static final LocalDateTime NOON = LocalDateTime.of(2027, 1, 1, 12, 0);

    private NetworkZone zone;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("zone-1");
    }

    @Test
    @DisplayName("should expose constructor values and be active by default")
    void shouldExposeConstructorValues() {
        Equipment equipment = new TestProductionUnit("p-1", "Producer", zone);

        assertEquals("p-1", equipment.getId());
        assertEquals("Producer", equipment.getName());
        assertSame(zone, equipment.getNetworkZone());
        assertTrue(equipment.isActive());
    }

    @Test
    @DisplayName("should switch the active state on and off")
    void shouldSwitchActiveState() {
        Equipment equipment = new TestLoadUnit("l-1", "Load", zone);

        equipment.setActive(false);
        assertFalse(equipment.isActive());

        equipment.setActive(true);
        assertTrue(equipment.isActive());
    }

    @Test
    @DisplayName("should reject a null or blank id, a null or blank name, and a null zone")
    void shouldRejectInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new TestLoadUnit(null, "Load", zone));
        assertThrows(IllegalArgumentException.class, () -> new TestLoadUnit(" ", "Load", zone));
        assertThrows(IllegalArgumentException.class, () -> new TestLoadUnit("l-1", null, zone));
        assertThrows(IllegalArgumentException.class, () -> new TestLoadUnit("l-1", " ", zone));
        assertThrows(IllegalArgumentException.class, () -> new TestLoadUnit("l-1", "Load", null));
    }

    @Test
    @DisplayName("should use a ProductionUnit as a Producer that reads the network zone")
    void shouldUseProductionUnitAsProducer() {
        zone.updateEnvironment(0.5, 0.0, 20.0);
        Producer producer = new TestProductionUnit("p-1", "Producer", zone);

        assertEquals(10.0, producer.getProductionCapacity(), 1e-9);
        assertEquals(5.0, producer.produceEnergy(NOON), 1e-9);
    }

    @Test
    @DisplayName("should use a LoadUnit as a Consumer")
    void shouldUseLoadUnitAsConsumer() {
        Consumer consumer = new TestLoadUnit("l-1", "Load", zone);

        assertEquals(2.0, consumer.getEnergyNeed(), 1e-9);
        assertEquals(2.0, consumer.consumeEnergy(NOON), 1e-9);
    }

    @Test
    @DisplayName("should use a StorageUnit as a Storable")
    void shouldUseStorageUnitAsStorable() {
        Storable storage = new TestStorageUnit("s-1", "Storage", zone);

        assertEquals(4.0, storage.store(4.0), 1e-9);
        assertEquals(3.0, storage.discharge(3.0), 1e-9);
        assertEquals(1.0, storage.getStorageLevel(), 1e-9);
    }

    @Test
    @DisplayName("should use a LoadProductionUnit as a Consumer, a Producer, and a Storable")
    void shouldUseLoadProductionUnitInAllRoles() {
        TestLoadProductionUnit unit = new TestLoadProductionUnit("lp-1", "Bidirectional", zone);
        Consumer consumer = unit;
        Producer producer = unit;
        Storable storage = unit;

        assertEquals(5.0, consumer.consumeEnergy(NOON), 1e-9);
        assertEquals(5.0, storage.getStorageLevel(), 1e-9);
        assertEquals(5.0, producer.produceEnergy(NOON), 1e-9);
        assertEquals(0.0, storage.getStorageLevel(), 1e-9);
    }

    /** Producer whose output is proportional to the zone sunlight. */
    private static final class TestProductionUnit extends ProductionUnit {

        private TestProductionUnit(String id, String name, NetworkZone networkZone) {
            super(id, name, networkZone);
        }

        @Override
        public double produceEnergy(LocalDateTime instant) {
            return getProductionCapacity() * getNetworkZone().getSunlight();
        }

        @Override
        public double getProductionCapacity() {
            return 10.0;
        }
    }

    /** Load with a constant energy need. */
    private static final class TestLoadUnit extends LoadUnit {

        private TestLoadUnit(String id, String name, NetworkZone networkZone) {
            super(id, name, networkZone);
        }

        @Override
        public double consumeEnergy(LocalDateTime instant) {
            return getEnergyNeed();
        }

        @Override
        public double getEnergyNeed() {
            return 2.0;
        }
    }

    /** Storage without capacity limit. */
    private static final class TestStorageUnit extends StorageUnit {

        private double level;

        private TestStorageUnit(String id, String name, NetworkZone networkZone) {
            super(id, name, networkZone);
        }

        @Override
        public double store(double quantity) {
            level += quantity;
            return quantity;
        }

        @Override
        public double discharge(double quantity) {
            double delivered = Math.min(quantity, level);
            level -= delivered;
            return delivered;
        }

        @Override
        public double getStorageLevel() {
            return level;
        }
    }

    /** Bidirectional unit of 5 kWh that charges when consuming and discharges when producing. */
    private static final class TestLoadProductionUnit extends LoadProductionUnit {

        private static final double CAPACITY = 5.0;

        private double level;

        private TestLoadProductionUnit(String id, String name, NetworkZone networkZone) {
            super(id, name, networkZone);
        }

        @Override
        public double consumeEnergy(LocalDateTime instant) {
            return store(getEnergyNeed());
        }

        @Override
        public double getEnergyNeed() {
            return CAPACITY - level;
        }

        @Override
        public double produceEnergy(LocalDateTime instant) {
            return discharge(getProductionCapacity());
        }

        @Override
        public double getProductionCapacity() {
            return level;
        }

        @Override
        public double store(double quantity) {
            double stored = Math.min(quantity, CAPACITY - level);
            level += stored;
            return stored;
        }

        @Override
        public double discharge(double quantity) {
            double delivered = Math.min(quantity, level);
            level -= delivered;
            return delivered;
        }

        @Override
        public double getStorageLevel() {
            return level;
        }
    }
}
