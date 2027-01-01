package fr.ensta.agoraenergie.service;

import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.equipment.ElectricVehicleV2G;
import fr.ensta.agoraenergie.model.equipment.HomeBattery;
import fr.ensta.agoraenergie.model.equipment.SolarPanel;
import fr.ensta.agoraenergie.model.equipment.WashingMachine;
import fr.ensta.agoraenergie.model.market.EnergyMarket;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit and integration tests for {@link CommunityManager}.
 */
class CommunityManagerTest {

    private static final double EPSILON = 1e-5;
    private static final LocalDateTime START_TIME = LocalDateTime.of(2026, 6, 21, 12, 0);

    private NetworkZone zone;
    private EnergyMarket market;
    private CommunityManager manager;
    private TestMember producerMember;
    private TestMember consumerMember;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-MAIN");
        zone.updateEnvironment(1.0, 5.0, 22.0);
        market = new EnergyMarket();
        manager = new CommunityManager(zone, market, START_TIME);

        Contract standardContract = new TestContract("CTR-1", 0.25, 0.10, null);
        producerMember = new TestMember("M-PROD", 100.0, standardContract);
        consumerMember = new TestMember("M-CONS", 100.0, standardContract);
    }

    @Test
    void constructorAndConfigurationShouldValidateArguments() {
        assertEquals(zone, manager.getNetworkZone());
        assertEquals(market, manager.getEnergyMarket());
        assertEquals(START_TIME, manager.getCurrentTime());
        assertEquals(Duration.ofHours(1), manager.getTimeStep());
        assertEquals(0.0, manager.getCollectiveSelfConsumptionRate(), EPSILON);
        assertEquals(0.0, manager.getMemberSavings(null), EPSILON);

        manager.setTimeStep(Duration.ofDays(1));
        assertEquals(Duration.ofDays(1), manager.getTimeStep());

        assertThrows(IllegalArgumentException.class,
                () -> new CommunityManager(null, market, START_TIME));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityManager(zone, null, START_TIME));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityManager(zone, market, null));
        assertThrows(IllegalArgumentException.class,
                () -> manager.setTimeStep(Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> manager.setTimeStep(Duration.ofHours(-1)));
    }

    @Test
    void memberRegistryShouldAddFindAndRemoveMembersSafely() {
        manager.addMember(producerMember);
        assertEquals(1, manager.getMembers().size());
        assertTrue(manager.findMemberById("M-PROD").isPresent());
        assertTrue(manager.findMemberById(null).isEmpty());

        assertThrows(IllegalArgumentException.class, () -> manager.addMember(null));
        assertThrows(IllegalArgumentException.class, () -> manager.addMember(producerMember));

        assertTrue(manager.removeMember("M-PROD"));
        assertFalse(manager.removeMember("M-PROD"));
        assertFalse(manager.removeMember(null));
    }

    @Test
    void simulationStepShouldTradeSurplusLocallyComputeKpisAndRecordHistories() {
        // Producer generates 6 kWh (30 m2 * 0.20 * 1.0)
        producerMember.addEquipment(new SolarPanel("SP-1", "Roof PV", zone, 30.0, 0.20));
        // Consumer needs 3 kWh (Standard washing machine 3.0 kW)
        consumerMember.addEquipment(new WashingMachine(
                "WM-1", "Washer", zone, 3.0, 0.30, WashingMachine.WashProgram.STANDARD));

        manager.addMember(producerMember);
        manager.addMember(consumerMember);

        CommunityManager.SimulationStepReport report = manager.runSimulationStep();

        assertEquals(START_TIME, report.timestamp());
        assertEquals(START_TIME.plusHours(1), manager.getCurrentTime());
        assertEquals(6.0, report.totalProducedKwh(), EPSILON);
        assertEquals(3.0, report.totalConsumedKwh(), EPSILON);
        assertEquals(3.0, report.localTradedKwh(), EPSILON);
        assertEquals(1, report.transactionsCount());
        assertEquals(0.0, report.gridImportedKwh(), EPSILON);
        assertEquals(3.0, report.gridExportedKwh(), EPSILON);

        // 3 kWh out of 6 kWh produced was consumed locally -> 50% collective self-consumption
        assertEquals(0.50, manager.getCollectiveSelfConsumptionRate(), EPSILON);
        assertTrue(manager.getTotalCommunitySavings() > 0.0);
        assertTrue(manager.getMemberSavings("M-CONS") > 0.0);
        assertTrue(manager.getMemberSavings("M-PROD") > 0.0);
        assertEquals(1, manager.getTransactionHistory().size());
        assertEquals(1, manager.getStepHistory().size());
        assertEquals(6.0, producerMember.getProductionHistory().get(START_TIME), EPSILON);
        assertEquals(3.0, consumerMember.getConsumptionHistory().get(START_TIME), EPSILON);
    }

    @Test
    void simulationShouldUseBatteryBufferingV2gDischargeAndDeferExpensiveAppliances() {
        // Producer has solar + battery: 4 kWh production, 1.5 kWh ECO washer -> 2.5 kWh surplus stored in battery
        producerMember.addEquipment(new SolarPanel("SP-1", "PV", zone, 20.0, 0.20));
        HomeBattery battery = new HomeBattery("BAT-1", "Battery", zone, 10.0, 0.0, 5.0, 1.0, 0.0);
        producerMember.addEquipment(battery);
        // Appliance with very low price ceiling (0.05 < default market 0.16) should defer
        WashingMachine cheapOnly = new WashingMachine("WM-DEFER", "Cheap Washer", zone, 2.0, 0.05);
        producerMember.addEquipment(cheapOnly);

        // Consumer has EV with 30 kWh (20 kWh V2G available) + 4 kW load -> V2G covers deficit locally
        ElectricVehicleV2G ev = new ElectricVehicleV2G("EV-1", "EV", zone, 50.0, 40.0, 5.0, 5.0);
        consumerMember.addEquipment(ev);
        consumerMember.addEquipment(new WashingMachine(
                "WM-2", "High Load", zone, 2.0, 0.30, WashingMachine.WashProgram.INTENSIVE));

        manager.addMember(producerMember);
        manager.addMember(consumerMember);

        List<CommunityManager.SimulationStepReport> reports = manager.runSimulation(2);

        assertEquals(2, reports.size());
        // Washer with 0.05 ceiling was deferred both steps
        assertEquals(3, cheapOnly.getRemainingCycleHours());
        // Battery absorbed solar surplus
        assertTrue(battery.getStorageLevel() > 0.0);
        // EV discharged to cover part of consumer's deficit
        assertTrue(ev.getStorageLevel() < 40.0);
        assertEquals(8.0, manager.getTotalProducedKwh(), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> manager.runSimulation(0));
    }

    @Test
    void expiredContractAndInsufficientBalanceShouldEmitZoneAlertsGracefully() {
        Contract expired = new TestContract("CTR-EXP", 0.25, 0.10, START_TIME.minusDays(1));
        TestMember expiredSeller = new TestMember("M-EXP", 50.0, expired);
        expiredSeller.addEquipment(new SolarPanel("SP-E", "PV", zone, 20.0, 0.20));

        Contract valid = new TestContract("CTR-OK", 0.25, 0.10, START_TIME.plusYears(1));
        TestMember brokeBuyer = new TestMember("M-BROKE", 0.01, valid);
        brokeBuyer.addEquipment(new WashingMachine(
                "WM-B", "Washer", zone, 4.0, 0.30, WashingMachine.WashProgram.STANDARD));
        TestMember validSeller = new TestMember("M-SELL", 50.0, valid);
        validSeller.addEquipment(new SolarPanel("SP-S", "PV", zone, 20.0, 0.20));

        manager.addMember(expiredSeller);
        manager.addMember(brokeBuyer);
        manager.addMember(validSeller);

        manager.runSimulationStep();

        assertFalse(manager.getAlertHistory().isEmpty());
        assertTrue(manager.getAlertHistory().stream().anyMatch(msg -> msg.contains("Offer rejected")));
        assertTrue(manager.getAlertHistory().stream().anyMatch(msg -> msg.contains("Market clearing halted")));
    }

    @Test
    void neighborSuggestionsShouldPrioritizeAvailabilityAndShorterNetworkDistance() {
        TestMember nearNeighbor = new TestMember("M-NEAR", 100.0, new TestContract("C-N", 0.25, 0.10, null));
        TestMember farNeighbor = new TestMember("M-FAR", 100.0, new TestContract("C-F", 0.25, 0.10, null));

        // Both have identical battery headroom (5 kWh) and identical stored energy (5 kWh)
        nearNeighbor.addEquipment(new HomeBattery("B-N", "Near Bat", zone, 10.0, 5.0, 5.0));
        farNeighbor.addEquipment(new HomeBattery("B-F", "Far Bat", zone, 10.0, 5.0, 5.0));

        zone.setDistance(producerMember, nearNeighbor, 0.5);
        zone.setDistance(producerMember, farNeighbor, 10.0);

        manager.addMember(producerMember);
        manager.addMember(nearNeighbor);
        manager.addMember(farNeighbor);

        Optional<CommunityMember> bestAbsorber = manager.suggestBestMemberToAbsorbSurplus(producerMember, 4.0);
        Optional<CommunityMember> bestSupplier = manager.suggestBestMemberToCoverDeficit(producerMember, 4.0);

        assertTrue(bestAbsorber.isPresent());
        assertEquals("M-NEAR", bestAbsorber.get().getId());
        assertTrue(bestSupplier.isPresent());
        assertEquals("M-NEAR", bestSupplier.get().getId());

        assertThrows(IllegalArgumentException.class,
                () -> manager.suggestBestMemberToAbsorbSurplus(null, 4.0));
        assertThrows(IllegalArgumentException.class,
                () -> manager.suggestBestMemberToAbsorbSurplus(producerMember, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> manager.suggestBestMemberToCoverDeficit(null, 4.0));
        assertThrows(IllegalArgumentException.class,
                () -> manager.suggestBestMemberToCoverDeficit(producerMember, -2.0));
    }

    private static final class TestContract extends Contract {

        private TestContract(String id, double gridBuyPrice, double gridSellPrice, LocalDateTime expirationDate) {
            super(id, gridBuyPrice, gridSellPrice, expirationDate);
        }
    }

    private static final class TestMember extends CommunityMember {

        private TestMember(String id, double initialBalance, Contract contract) {
            super(id, initialBalance, contract);
        }
    }
}
