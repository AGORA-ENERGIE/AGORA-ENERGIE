package fr.ensta.agoraenergie.service;

import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.pricing.FixedPricing;
import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.FixedContract;
import fr.ensta.agoraenergie.model.equipment.ElectricVehicleV2G;
import fr.ensta.agoraenergie.model.equipment.HomeBattery;
import fr.ensta.agoraenergie.model.equipment.SolarPanel;
import fr.ensta.agoraenergie.model.equipment.WashingMachine;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.member.ProfessionalProsumer;
import fr.ensta.agoraenergie.model.member.ResidentialProsumer;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit and end-to-end integration tests for {@link CommunityManager} backed by
 * Irving's real {@link fr.ensta.agoraenergie.market.service.MarketService} and
 * Matheus's real {@link NetworkZone}, {@link Contract}, and {@link CommunityMember} classes.
 */
class CommunityManagerTest {

    private static final double EPSILON = 1e-4;
    private static final LocalDate YEAR_START = LocalDate.of(2026, 1, 1);
    private static final LocalDate YEAR_END = LocalDate.of(2026, 12, 31);
    private static final LocalDateTime START_TIME = LocalDateTime.of(2026, 6, 21, 12, 0);

    private NetworkZone zone;
    private CommunityManager manager;
    private ResidentialProsumer producerMember;
    private ResidentialProsumer consumerMember;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-MAIN", 100.0, 0.02);
        zone.updateEnvironment(1.0, 5.0, 22.0);
        manager = new CommunityManager(zone, START_TIME);

        Contract standardContract = new FixedContract("CTR-1", YEAR_START, YEAR_END, 10.0, 0.25, 0.10);
        producerMember = new ResidentialProsumer(
                "M-PROD", "Solar House", "1 Rue Soleil", 1.0, 100.0, standardContract, 3, true, false);
        consumerMember = new ResidentialProsumer(
                "M-CONS", "City Flat", "2 Rue Centre", 2.0, 100.0, standardContract, 2, false, false);
    }

    @Test
    void constructorAndConfigurationShouldValidateArguments() {
        assertEquals(zone, manager.getNetworkZone());
        assertNotNull(manager.getMarketService());
        assertEquals(START_TIME, manager.getCurrentTime());
        assertEquals(Duration.ofHours(1), manager.getTimeStep());
        assertEquals(0.0, manager.getCollectiveSelfConsumptionRate(), EPSILON);
        assertEquals(0.0, manager.getMemberSavings(null), EPSILON);

        manager.setTimeStep(Duration.ofDays(1));
        assertEquals(Duration.ofDays(1), manager.getTimeStep());

        manager.setPricingStrategy(new FixedPricing(new BigDecimal("0.17")));
        assertEquals("FIXED", manager.getMarketService().getPricingStrategyName());

        assertThrows(IllegalArgumentException.class, () -> new CommunityManager(null, START_TIME));
        assertThrows(IllegalArgumentException.class, () -> new CommunityManager(zone, null));
        assertThrows(IllegalArgumentException.class, () -> manager.setTimeStep(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> manager.setTimeStep(Duration.ofHours(-1)));
        assertThrows(IllegalArgumentException.class, () -> manager.setPricingStrategy(null));
    }

    @Test
    void memberRegistryShouldAddFindAndRemoveMembersSafely() {
        manager.addMember(producerMember);
        assertEquals(1, manager.getMembers().size());
        assertTrue(zone.hasMember("M-PROD"));
        assertTrue(manager.findMemberById("M-PROD").isPresent());
        assertTrue(manager.findMemberById(null).isEmpty());

        assertThrows(IllegalArgumentException.class, () -> manager.addMember(null));
        assertThrows(IllegalArgumentException.class, () -> manager.addMember(producerMember));

        assertTrue(manager.removeMember("M-PROD"));
        assertFalse(zone.hasMember("M-PROD"));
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
        assertEquals(0.0, manager.getTotalGridImportedKwh(), EPSILON);
        assertEquals(3.0, manager.getTotalGridExportedKwh(), EPSILON);
    }

    @Test
    void simulationShouldUseBatteryBufferingV2gDischargeAndDeferExpensiveAppliances() {
        producerMember.addEquipment(new SolarPanel("SP-1", "PV", zone, 20.0, 0.20));
        HomeBattery battery = new HomeBattery("BAT-1", "Battery", zone, 10.0, 0.0, 5.0, 1.0, 0.0);
        producerMember.addEquipment(battery);
        // Appliance with very low price ceiling (0.05 < default market 0.16) should defer
        WashingMachine cheapOnly = new WashingMachine("WM-DEFER", "Cheap Washer", zone, 2.0, 0.05);
        producerMember.addEquipment(cheapOnly);

        ElectricVehicleV2G ev = new ElectricVehicleV2G("EV-1", "EV", zone, 50.0, 40.0, 5.0, 5.0);
        consumerMember.addEquipment(ev);
        consumerMember.addEquipment(new WashingMachine(
                "WM-2", "High Load", zone, 2.0, 0.30, WashingMachine.WashProgram.INTENSIVE));

        manager.addMember(producerMember);
        manager.addMember(consumerMember);

        List<CommunityManager.SimulationStepReport> reports = manager.runSimulation(2);

        assertEquals(2, reports.size());
        assertEquals(3, cheapOnly.getRemainingCycleHours());
        assertTrue(battery.getStorageLevel() > 0.0);
        assertTrue(ev.getStorageLevel() < 40.0);
        assertEquals(8.0, manager.getTotalProducedKwh(), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> manager.runSimulation(0));
    }

    @Test
    void expiredContractAndInsufficientFundsShouldTriggerAlertsGracefully() {
        Contract expired = new FixedContract(
                "CTR-EXP", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), 10.0, 0.25, 0.10);
        ResidentialProsumer expiredSeller = new ResidentialProsumer(
                "M-EXP", "Expired House", "3 Rue Old", 1.0, 50.0, expired, 2, true, false);
        expiredSeller.addEquipment(new SolarPanel("SP-E", "PV", zone, 20.0, 0.20));

        Contract valid = new FixedContract("CTR-OK", YEAR_START, YEAR_END, 10.0, 0.25, 0.10);
        ResidentialProsumer brokeBuyer = new ResidentialProsumer(
                "M-BROKE", "Broke Flat", "4 Rue Zero", 2.0, 0.01, 0.0, 30.0, valid, 1, false, false);
        brokeBuyer.addEquipment(new WashingMachine(
                "WM-B", "Washer", zone, 4.0, 0.30, WashingMachine.WashProgram.STANDARD));

        manager.addMember(expiredSeller);
        manager.addMember(brokeBuyer);

        manager.runSimulationStep();

        assertFalse(manager.getAlertHistory().isEmpty());
        assertTrue(manager.getAlertHistory().stream().anyMatch(msg -> msg.contains("Offer rejected")));
    }

    @Test
    void manualOfferSubmissionAndNeighborSuggestionsShouldWorkCorrectly() throws Exception {
        Contract valid = new FixedContract("CTR-N", YEAR_START, YEAR_END, 10.0, 0.25, 0.10);
        ResidentialProsumer nearNeighbor = new ResidentialProsumer(
                "M-NEAR", "Near House", "1A Rue", 1.5, 100.0, valid, 2, false, true);
        ProfessionalProsumer farNeighbor = new ProfessionalProsumer(
                "M-FAR", "Far Condo", "99 Rue Loin", 11.0, 500.0, valid, "SIRET-999", 100.0, 0.05);

        nearNeighbor.addEquipment(new HomeBattery("B-N", "Near Bat", zone, 10.0, 5.0, 5.0));
        farNeighbor.addEquipment(new HomeBattery("B-F", "Far Bat", zone, 10.0, 5.0, 5.0));

        zone.setDistance(producerMember, nearNeighbor, 0.5);
        zone.setDistance(producerMember, farNeighbor, 10.0);

        manager.addMember(producerMember);
        manager.addMember(nearNeighbor);
        manager.addMember(farNeighbor);

        assertNotNull(manager.submitManualOffer("M-PROD", OfferType.SELL, 2.0, 0.15));
        assertEquals(1, producerMember.getActiveOffers().size());
        assertThrows(IllegalArgumentException.class,
                () -> manager.submitManualOffer("UNKNOWN", OfferType.BUY, 1.0, 0.20));
        assertThrows(IllegalArgumentException.class,
                () -> manager.submitManualOffer("M-PROD", null, 1.0, 0.20));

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
}
