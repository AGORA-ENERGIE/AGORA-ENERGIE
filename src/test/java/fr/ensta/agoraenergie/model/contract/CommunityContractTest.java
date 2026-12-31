package fr.ensta.agoraenergie.model.contract;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link CommunityContract} and polymorphic {@link Contract} billing.
 */
class CommunityContractTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    private CommunityContract contract;

    @BeforeEach
    void setUp() {
        // Base 0.20 EUR/kWh with 20% local discount -> 0.16 EUR/kWh
        // Base feed-in 0.10 EUR/kWh + 0.03 EUR/kWh bonus -> 0.13 EUR/kWh
        contract = new CommunityContract(
                "CTR-COM-001", START, END, 8.0, 0.20, 0.20, 0.10, 0.03);
    }

    @Test
    void constructorShouldInitializeAllFieldsCorrectly() {
        assertEquals("CTR-COM-001", contract.getContractId());
        assertEquals(0.20, contract.getBaseUnitPrice(), EPSILON);
        assertEquals(0.20, contract.getLocalDiscountRate(), EPSILON);
        assertEquals(0.10, contract.getBaseFeedInTariff(), EPSILON);
        assertEquals(0.03, contract.getCommunityBonusRate(), EPSILON);
        assertEquals(CommunityContract.CONTRACT_TYPE, contract.getContractType());
    }

    @Test
    void constructorShouldAllowZeroDiscountAndZeroBonus() {
        CommunityContract noBonus = new CommunityContract(
                "CTR-COM-002", START, END, 5.0, 0.20, 0.0, 0.10, 0.0);
        LocalDateTime now = LocalDateTime.of(2026, 4, 1, 12, 0);

        assertEquals(0.20, noBonus.getUnitPrice(now), EPSILON);
        assertEquals(0.10, noBonus.getFeedInTariff(now), EPSILON);
        assertEquals(0.0, noBonus.calculateLocalSavings(10.0, now), EPSILON);
    }

    @Test
    void constructorShouldRejectInvalidCommunityParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.0, 0.15, 0.10, 0.02));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.20, -0.05, 0.10, 0.02));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.20, 1.0, 0.10, 0.02));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.20, Double.NaN, 0.10, 0.02));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.20, 0.15, -0.01, 0.02));
        assertThrows(IllegalArgumentException.class,
                () -> new CommunityContract("CTR-C", START, END, 5.0, 0.20, 0.15, 0.10, -0.02));
    }

    @Test
    void pricingAndSavingsShouldApplyDiscountAndSharingBonus() {
        LocalDateTime validTime = LocalDateTime.of(2026, 8, 20, 15, 0);

        assertEquals(0.16, contract.getUnitPrice(validTime), EPSILON);
        assertEquals(0.13, contract.getFeedInTariff(validTime), EPSILON);
        assertEquals(1.60, contract.calculateEnergyCost(10.0, validTime), EPSILON);
        assertEquals(1.30, contract.calculateFeedInCredit(10.0, validTime), EPSILON);
        assertEquals(0.40, contract.calculateLocalSavings(10.0, validTime), EPSILON);
    }

    @Test
    void methodsShouldRejectNullTimestampsAndExpiredDates() {
        LocalDateTime expiredTime = LocalDateTime.of(2027, 2, 1, 10, 0);

        assertThrows(IllegalArgumentException.class, () -> contract.getUnitPrice(null));
        assertThrows(IllegalArgumentException.class, () -> contract.getFeedInTariff(null));
        assertThrows(IllegalArgumentException.class, () -> contract.calculateLocalSavings(10.0, null));
        assertThrows(IllegalArgumentException.class,
                () -> contract.calculateLocalSavings(-2.0, LocalDateTime.of(2026, 5, 1, 10, 0)));
        assertThrows(IllegalStateException.class, () -> contract.calculateLocalSavings(10.0, expiredTime));
    }

    @Test
    void polymorphicContractComparisonShouldWorkAcrossAllSubclasses() {
        LocalDateTime peakTime = LocalDateTime.of(2026, 6, 15, 18, 0);
        Contract fixed = new FixedContract("C1", START, END, 10.0, 0.22, 0.10);
        Contract variable = new VariableContract("C2", START, END, 10.0, 0.28, 0.14, 0.50);
        Contract community = contract;

        double fixedCost = fixed.calculateEnergyCost(10.0, peakTime);
        double variableCost = variable.calculateEnergyCost(10.0, peakTime);
        double communityCost = community.calculateEnergyCost(10.0, peakTime);

        assertTrue(communityCost < fixedCost);
        assertTrue(fixedCost < variableCost);
    }
}
