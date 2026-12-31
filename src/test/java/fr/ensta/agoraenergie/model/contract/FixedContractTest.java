package fr.ensta.agoraenergie.model.contract;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link FixedContract} and shared base behavior from {@link Contract}.
 */
class FixedContractTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    private FixedContract contract;

    @BeforeEach
    void setUp() {
        contract = new FixedContract("CTR-FIX-001", START, END, 12.50, 0.22, 0.10);
    }

    @Test
    void constructorShouldInitializeFieldsCorrectly() {
        assertEquals("CTR-FIX-001", contract.getContractId());
        assertEquals(START, contract.getStartDate());
        assertEquals(END, contract.getEndDate());
        assertEquals(12.50, contract.getMonthlySubscriptionFee(), EPSILON);
        assertEquals(0.22, contract.getFixedUnitPrice(), EPSILON);
        assertEquals(0.10, contract.getFixedFeedInTariff(), EPSILON);
        assertEquals(FixedContract.CONTRACT_TYPE, contract.getContractType());
        assertFalse(contract.isTerminated());
    }

    @Test
    void constructorShouldTrimContractIdAndAllowZeroSubscriptionAndFeedIn() {
        FixedContract trimmed = new FixedContract("  CTR-002  ", START, START, 0.0, 0.18, 0.0);
        assertEquals("CTR-002", trimmed.getContractId());
        assertEquals(0.0, trimmed.getMonthlySubscriptionFee(), EPSILON);
        assertEquals(0.0, trimmed.getFixedFeedInTariff(), EPSILON);
    }

    @Test
    void constructorShouldRejectInvalidBaseArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract(null, START, END, 10.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("   ", START, END, 10.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", null, END, 10.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, null, 10.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", END, START, 10.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, -1.0, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, Double.NaN, 0.20, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, Double.POSITIVE_INFINITY, 0.20, 0.10));
    }

    @Test
    void constructorShouldRejectInvalidFixedTariffs() {
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, 10.0, 0.0, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, 10.0, -0.15, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, 10.0, Double.NaN, 0.10));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, 10.0, 0.20, -0.05));
        assertThrows(IllegalArgumentException.class,
                () -> new FixedContract("CTR-1", START, END, 10.0, 0.20, Double.POSITIVE_INFINITY));
    }

    @Test
    void validityChecksShouldHandleBoundaryDatesAndTermination() {
        assertFalse(contract.isActiveOn(START.minusDays(1)));
        assertTrue(contract.isActiveOn(START));
        assertTrue(contract.isActiveOn(LocalDate.of(2026, 6, 15)));
        assertTrue(contract.isActiveOn(END));
        assertFalse(contract.isActiveOn(END.plusDays(1)));

        assertFalse(contract.isExpired(END));
        assertTrue(contract.isExpired(END.plusDays(1)));

        contract.terminate();
        assertTrue(contract.isTerminated());
        assertFalse(contract.isActiveOn(LocalDate.of(2026, 6, 15)));
    }

    @Test
    void validityChecksShouldRejectNullDate() {
        assertThrows(IllegalArgumentException.class, () -> contract.isActiveOn(null));
        assertThrows(IllegalArgumentException.class, () -> contract.isExpired(null));
    }

    @Test
    void unitPriceAndFeedInTariffShouldBeConstantAcrossDay() {
        LocalDateTime morning = LocalDateTime.of(2026, 5, 10, 3, 0);
        LocalDateTime evening = LocalDateTime.of(2026, 5, 10, 19, 30);

        assertEquals(0.22, contract.getUnitPrice(morning), EPSILON);
        assertEquals(0.22, contract.getUnitPrice(evening), EPSILON);
        assertEquals(0.10, contract.getFeedInTariff(morning), EPSILON);
        assertEquals(0.10, contract.getFeedInTariff(evening), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> contract.getUnitPrice(null));
        assertThrows(IllegalArgumentException.class, () -> contract.getFeedInTariff(null));
    }

    @Test
    void calculateEnergyCostAndFeedInCreditShouldReturnExpectedAmounts() {
        LocalDateTime validTime = LocalDateTime.of(2026, 6, 15, 14, 0);

        assertEquals(2.20, contract.calculateEnergyCost(10.0, validTime), EPSILON);
        assertEquals(0.0, contract.calculateEnergyCost(0.0, validTime), EPSILON);
        assertEquals(0.50, contract.calculateFeedInCredit(5.0, validTime), EPSILON);
        assertEquals(0.0, contract.calculateFeedInCredit(0.0, validTime), EPSILON);
    }

    @Test
    void calculateEnergyCostAndCreditShouldRejectInvalidInputs() {
        LocalDateTime validTime = LocalDateTime.of(2026, 6, 15, 14, 0);

        assertThrows(IllegalArgumentException.class, () -> contract.calculateEnergyCost(-1.0, validTime));
        assertThrows(IllegalArgumentException.class, () -> contract.calculateEnergyCost(Double.NaN, validTime));
        assertThrows(IllegalArgumentException.class,
                () -> contract.calculateEnergyCost(Double.POSITIVE_INFINITY, validTime));
        assertThrows(IllegalArgumentException.class, () -> contract.calculateEnergyCost(5.0, null));

        assertThrows(IllegalArgumentException.class, () -> contract.calculateFeedInCredit(-1.0, validTime));
        assertThrows(IllegalArgumentException.class, () -> contract.calculateFeedInCredit(5.0, null));
    }

    @Test
    void billingShouldFailWhenContractIsExpiredNotStartedOrTerminated() {
        LocalDateTime beforeStart = LocalDateTime.of(2025, 12, 31, 23, 0);
        LocalDateTime afterEnd = LocalDateTime.of(2027, 1, 1, 0, 0);
        LocalDateTime validTime = LocalDateTime.of(2026, 6, 15, 14, 0);

        assertThrows(IllegalStateException.class, () -> contract.calculateEnergyCost(10.0, beforeStart));
        assertThrows(IllegalStateException.class, () -> contract.calculateEnergyCost(10.0, afterEnd));
        assertThrows(IllegalStateException.class, () -> contract.calculateFeedInCredit(10.0, afterEnd));

        contract.terminate();
        assertThrows(IllegalStateException.class, () -> contract.calculateEnergyCost(10.0, validTime));
        assertThrows(IllegalStateException.class, () -> contract.calculateFeedInCredit(10.0, validTime));
    }

    @Test
    void equalsHashCodeAndToStringShouldFollowContractIdIdentity() {
        FixedContract sameId = new FixedContract("CTR-FIX-001", START, END, 99.0, 0.50, 0.25);
        FixedContract differentId = new FixedContract("CTR-FIX-002", START, END, 12.50, 0.22, 0.10);

        assertEquals(contract, contract);
        assertEquals(contract, sameId);
        assertEquals(contract.hashCode(), sameId.hashCode());
        assertNotEquals(contract, differentId);
        assertNotEquals(contract, null);
        assertNotEquals(contract, "CTR-FIX-001");

        String text = contract.toString();
        assertTrue(text.contains("FixedContract"));
        assertTrue(text.contains("CTR-FIX-001"));
        assertTrue(text.contains("FIXED"));
    }
}
