package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.CommunityContract;
import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.FixedContract;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ResidentialProsumer} and shared base behavior from {@link CommunityMember}.
 */
class ResidentialProsumerTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);
    private static final LocalDateTime TIME_NOON = LocalDateTime.of(2026, 6, 15, 12, 0);

    private Contract fixedContract;
    private ResidentialProsumer household;

    @BeforeEach
    void setUp() {
        fixedContract = new FixedContract("CTR-RES-1", START, END, 10.0, 0.20, 0.10);
        household = new ResidentialProsumer(
                "RES-001", "Dupont Family", "12 Rue des Lilas", 1.2,
                100.0, fixedContract, 4, true, false);
    }

    @Test
    void constructorShouldInitializeFieldsAndDefaultsCorrectly() {
        assertEquals("RES-001", household.getId());
        assertEquals("Dupont Family", household.getName());
        assertEquals("12 Rue des Lilas", household.getAddress());
        assertEquals(1.2, household.getNetworkPositionKm(), EPSILON);
        assertEquals(100.0, household.getBalance(), EPSILON);
        assertEquals(ResidentialProsumer.DEFAULT_OVERDRAFT_LIMIT_EUR, household.getOverdraftLimit(), EPSILON);
        assertEquals(-ResidentialProsumer.DEFAULT_OVERDRAFT_LIMIT_EUR, household.getMinAllowedBalance(), EPSILON);
        assertEquals(ResidentialProsumer.DEFAULT_MAX_STEP_VOLUME_KWH, household.getMaxStepVolumeKwh(), EPSILON);
        assertEquals(fixedContract, household.getContract());
        assertEquals(4, household.getHouseholdSize());
        assertTrue(household.isSolarEquipped());
        assertFalse(household.isBatteryEquipped());
        assertTrue(household.isEligibleForCommunityIncentive());
        assertEquals(ResidentialProsumer.MEMBER_TYPE, household.getMemberType());
    }

    @Test
    void constructorShouldRejectInvalidBaseAndResidentialArguments() {
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                null, "Name", "Addr", 0.5, 50.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "  ", "Addr", 0.5, 50.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "", 0.5, 50.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", -0.5, 50.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, Double.NaN, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, -51.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, 50.0, null, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, 50.0, fixedContract, 0, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, 50.0, -10.0, 20.0, fixedContract, 2, true, false));
        assertThrows(IllegalArgumentException.class, () -> new ResidentialProsumer(
                "R1", "Name", "Addr", 0.5, 50.0, 10.0, 0.0, fixedContract, 2, true, false));
    }

    @Test
    void equipmentFlagsShouldControlCommunityIncentiveEligibility() {
        household.setSolarEquipped(false);
        assertFalse(household.isSolarEquipped());
        assertFalse(household.isEligibleForCommunityIncentive());

        household.setBatteryEquipped(true);
        assertTrue(household.isBatteryEquipped());
        assertTrue(household.isEligibleForCommunityIncentive());
    }

    @Test
    void balanceOperationsShouldEnforceOverdraftLimitAndValidateInputs() {
        household.credit(25.0);
        assertEquals(125.0, household.getBalance(), EPSILON);

        household.debit(150.0);
        assertEquals(-25.0, household.getBalance(), EPSILON);

        household.updateBalance(-25.0);
        assertEquals(-50.0, household.getBalance(), EPSILON);

        // Further debit exceeds overdraft floor (-50 EUR)
        assertThrows(IllegalStateException.class, () -> household.debit(0.01));
        assertThrows(IllegalStateException.class, () -> household.updateBalance(-1.0));
        assertEquals(-50.0, household.getBalance(), EPSILON);

        household.updateBalance(60.0);
        assertEquals(10.0, household.getBalance(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> household.credit(-5.0));
        assertThrows(IllegalArgumentException.class, () -> household.debit(-5.0));
        assertThrows(IllegalArgumentException.class, () -> household.updateBalance(Double.NaN));
    }

    @Test
    void contractReplacementAndBillingShouldUpdateBalanceAndHistoriesAtomically() {
        CommunityContract communityContract = new CommunityContract(
                "CTR-COM-1", START, END, 5.0, 0.20, 0.25, 0.10, 0.05);
        household.setContract(communityContract);
        assertEquals(communityContract, household.getContract());
        assertThrows(IllegalArgumentException.class, () -> household.setContract(null));

        // 10 kWh consumption at 0.20 * 0.75 = 0.15 EUR/kWh -> 1.50 EUR debited
        double cost = household.billConsumption(10.0, TIME_NOON);
        assertEquals(1.50, cost, EPSILON);
        assertEquals(98.50, household.getBalance(), EPSILON);

        // 8 kWh injection at (0.10 + 0.05) = 0.15 EUR/kWh -> 1.20 EUR credited
        double revenue = household.creditProduction(8.0, TIME_NOON);
        assertEquals(1.20, revenue, EPSILON);
        assertEquals(99.70, household.getBalance(), EPSILON);

        assertEquals(10.0, household.getTotalConsumedKwh(), EPSILON);
        assertEquals(8.0, household.getTotalProducedKwh(), EPSILON);
        assertEquals(-2.0, household.getNetEnergyBalanceKwh(), EPSILON);

        // Expired timestamp fails without altering balance or history
        LocalDateTime expired = LocalDateTime.of(2027, 2, 1, 12, 0);
        assertThrows(IllegalStateException.class, () -> household.billConsumption(5.0, expired));
        assertEquals(99.70, household.getBalance(), EPSILON);
        assertEquals(10.0, household.getTotalConsumedKwh(), EPSILON);
    }

    @Test
    void historiesShouldMergePerTimestampEnforceVolumeCapAndRemainUnmodifiable() {
        household.recordProduction(TIME_NOON, 10.0);
        household.recordProduction(TIME_NOON, 5.0);
        household.recordConsumption(TIME_NOON, 12.0);

        Map<LocalDateTime, Double> prod = household.getProductionHistory();
        Map<LocalDateTime, Double> cons = household.getConsumptionHistory();
        assertEquals(15.0, prod.get(TIME_NOON), EPSILON);
        assertEquals(12.0, cons.get(TIME_NOON), EPSILON);
        assertThrows(UnsupportedOperationException.class, () -> prod.put(TIME_NOON, 99.0));
        assertThrows(UnsupportedOperationException.class, () -> cons.put(TIME_NOON, 99.0));

        // Exceeding 30 kWh single-step limit should be rejected
        assertThrows(IllegalArgumentException.class, () -> household.recordProduction(TIME_NOON, 20.0));
        assertThrows(IllegalArgumentException.class, () -> household.recordConsumption(TIME_NOON, 25.0));
        assertThrows(IllegalArgumentException.class, () -> household.billConsumption(25.0, TIME_NOON));
        assertThrows(IllegalArgumentException.class, () -> household.creditProduction(20.0, TIME_NOON));
        assertThrows(IllegalArgumentException.class, () -> household.recordProduction(null, 5.0));
        assertThrows(IllegalArgumentException.class, () -> household.recordConsumption(TIME_NOON, -1.0));
    }

    @Test
    void equalsHashCodeAndToStringShouldFollowMemberIdIdentity() {
        ResidentialProsumer sameId = new ResidentialProsumer(
                "RES-001", "Other Name", "Other Street", 5.0, 20.0, fixedContract, 1, false, false);
        ResidentialProsumer differentId = new ResidentialProsumer(
                "RES-002", "Dupont Family", "12 Rue des Lilas", 1.2, 100.0, fixedContract, 4, true, false);

        assertEquals(household, household);
        assertEquals(household, sameId);
        assertEquals(household.hashCode(), sameId.hashCode());
        assertNotEquals(household, differentId);
        assertNotEquals(household, null);
        assertNotEquals(household, "RES-001");

        String text = household.toString();
        assertTrue(text.contains("ResidentialProsumer"));
        assertTrue(text.contains("RES-001"));
        assertTrue(text.contains("RESIDENTIAL"));
    }
}
