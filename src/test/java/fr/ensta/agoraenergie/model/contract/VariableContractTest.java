package fr.ensta.agoraenergie.model.contract;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link VariableContract}.
 */
class VariableContractTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    private VariableContract defaultWindowContract;

    @BeforeEach
    void setUp() {
        defaultWindowContract = new VariableContract(
                "CTR-VAR-001", START, END, 15.0, 0.28, 0.14, 0.50);
    }

    @Test
    void defaultConstructorShouldConfigureStandardPeakHours() {
        assertEquals("CTR-VAR-001", defaultWindowContract.getContractId());
        assertEquals(0.28, defaultWindowContract.getPeakPrice(), EPSILON);
        assertEquals(0.14, defaultWindowContract.getOffPeakPrice(), EPSILON);
        assertEquals(VariableContract.DEFAULT_PEAK_START_HOUR, defaultWindowContract.getPeakStartHour());
        assertEquals(VariableContract.DEFAULT_PEAK_END_HOUR, defaultWindowContract.getPeakEndHour());
        assertEquals(0.50, defaultWindowContract.getFeedInRateRatio(), EPSILON);
        assertEquals(VariableContract.CONTRACT_TYPE, defaultWindowContract.getContractType());
    }

    @Test
    void customPeakHoursShouldBeRespectedAtBoundaries() {
        VariableContract custom = new VariableContract(
                "CTR-VAR-002", START, END, 10.0, 0.30, 0.15, 8, 20, 0.60);

        assertFalse(custom.isPeakHour(LocalDateTime.of(2026, 5, 1, 7, 59)));
        assertTrue(custom.isPeakHour(LocalDateTime.of(2026, 5, 1, 8, 0)));
        assertTrue(custom.isPeakHour(LocalDateTime.of(2026, 5, 1, 19, 59)));
        assertFalse(custom.isPeakHour(LocalDateTime.of(2026, 5, 1, 20, 0)));
    }

    @Test
    void constructorShouldRejectInvalidVariableParameters() {
        // Off-peak higher than peak
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.20, 0.25, 0.5));
        // Zero or negative prices
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.0, 0.10, 0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.20, 0.0, 0.5));
        // Invalid peak hour ranges
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, -1, 22, 0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, 24, 24, 0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, 10, 10, 0.5));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, 10, 25, 0.5));
        // Invalid feed-in ratio
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, -0.1));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, 1.1));
        assertThrows(IllegalArgumentException.class,
                () -> new VariableContract("CTR-V", START, END, 10.0, 0.25, 0.15, Double.NaN));
    }

    @Test
    void unitPriceAndFeedInShouldVaryBetweenPeakAndOffPeak() {
        LocalDateTime peakTime = LocalDateTime.of(2026, 7, 10, 12, 30);
        LocalDateTime offPeakTime = LocalDateTime.of(2026, 7, 10, 23, 0);

        assertEquals(0.28, defaultWindowContract.getUnitPrice(peakTime), EPSILON);
        assertEquals(0.14, defaultWindowContract.getFeedInTariff(peakTime), EPSILON);

        assertEquals(0.14, defaultWindowContract.getUnitPrice(offPeakTime), EPSILON);
        assertEquals(0.07, defaultWindowContract.getFeedInTariff(offPeakTime), EPSILON);
    }

    @Test
    void energyCostAndFeedInCreditShouldReflectTimeOfUseRates() {
        LocalDateTime peakTime = LocalDateTime.of(2026, 7, 10, 18, 0);
        LocalDateTime offPeakTime = LocalDateTime.of(2026, 7, 10, 2, 0);

        assertEquals(2.80, defaultWindowContract.calculateEnergyCost(10.0, peakTime), EPSILON);
        assertEquals(1.40, defaultWindowContract.calculateEnergyCost(10.0, offPeakTime), EPSILON);

        assertEquals(1.40, defaultWindowContract.calculateFeedInCredit(10.0, peakTime), EPSILON);
        assertEquals(0.70, defaultWindowContract.calculateFeedInCredit(10.0, offPeakTime), EPSILON);
    }

    @Test
    void isPeakHourShouldRejectNullTimestamp() {
        assertThrows(IllegalArgumentException.class, () -> defaultWindowContract.isPeakHour(null));
    }
}
