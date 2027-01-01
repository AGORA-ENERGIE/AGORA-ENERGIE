package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.FixedContract;
import fr.ensta.agoraenergie.model.contract.VariableContract;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ProfessionalProsumer}.
 */
class ProfessionalProsumerTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END_YEAR = LocalDate.of(2026, 12, 31);

    private Contract annualContract;
    private ProfessionalProsumer bakery;

    @BeforeEach
    void setUp() {
        annualContract = new VariableContract("CTR-PRO-1", START, END_YEAR, 35.0, 0.24, 0.12, 0.60);
        bakery = new ProfessionalProsumer(
                "PRO-001", "Boulangerie Soleil", "5 Avenue Jean Jaures", 2.5,
                1000.0, annualContract, "SIRET-81234567800019", 500.0, 0.05);
    }

    @Test
    void constructorShouldInitializeCommercialDefaultsAndHigherCapacities() {
        assertEquals("PRO-001", bakery.getId());
        assertEquals("Boulangerie Soleil", bakery.getName());
        assertEquals("SIRET-81234567800019", bakery.getRegistrationNumber());
        assertEquals(ProfessionalProsumer.MEMBER_TYPE, bakery.getMemberType());
        assertEquals(ProfessionalProsumer.DEFAULT_OVERDRAFT_LIMIT_EUR, bakery.getOverdraftLimit(), EPSILON);
        assertEquals(ProfessionalProsumer.DEFAULT_MAX_STEP_VOLUME_KWH, bakery.getMaxStepVolumeKwh(), EPSILON);
        assertEquals(500.0, bakery.getMinimumMonthlyCommitmentKwh(), EPSILON);
        assertEquals(0.05, bakery.getUnderCommitmentPenaltyPerKwh(), EPSILON);
    }

    @Test
    void professionalProsumerShouldRejectShortTermContractsAndInvalidCommercialArgs() {
        // 30-day contract violates the 90-day minimum duration for professional members
        Contract shortTerm = new FixedContract("CTR-SHORT", START, START.plusDays(30), 10.0, 0.20, 0.10);

        assertThrows(IllegalArgumentException.class, () -> new ProfessionalProsumer(
                "PRO-2", "Shop", "Addr", 1.0, 500.0, shortTerm, "SIRET-1", 200.0, 0.05));
        assertThrows(IllegalArgumentException.class, () -> bakery.setContract(shortTerm));
        assertThrows(IllegalArgumentException.class, () -> new ProfessionalProsumer(
                "PRO-2", "Shop", "Addr", 1.0, 500.0, null, "SIRET-1", 200.0, 0.05));
        assertThrows(IllegalArgumentException.class, () -> new ProfessionalProsumer(
                "PRO-2", "Shop", "Addr", 1.0, 500.0, annualContract, "   ", 200.0, 0.05));
        assertThrows(IllegalArgumentException.class, () -> new ProfessionalProsumer(
                "PRO-2", "Shop", "Addr", 1.0, 500.0, annualContract, "SIRET-1", -10.0, 0.05));
        assertThrows(IllegalArgumentException.class, () -> new ProfessionalProsumer(
                "PRO-2", "Shop", "Addr", 1.0, 500.0, annualContract, "SIRET-1", 200.0, -0.01));
    }

    @Test
    void professionalProsumerShouldHandleLargerVolumesAndLongTermContractSwap() {
        Contract valid90DayContract = new FixedContract(
                "CTR-90D", START, START.plusDays(90), 25.0, 0.18, 0.11);
        bakery.setContract(valid90DayContract);
        assertEquals(valid90DayContract, bakery.getContract());

        // 180 kWh is well above residential cap (30 kWh) but valid for professional cap (250 kWh)
        LocalDateTime morning = LocalDateTime.of(2026, 2, 10, 6, 0);
        double cost = bakery.billConsumption(180.0, morning);
        assertEquals(32.40, cost, EPSILON);
        assertEquals(967.60, bakery.getBalance(), EPSILON);
        assertEquals(180.0, bakery.getTotalConsumedKwh(), EPSILON);

        // Exceeding 250 kWh single-step professional limit still throws
        assertThrows(IllegalArgumentException.class, () -> bakery.recordConsumption(morning, 100.0));
    }

    @Test
    void commitmentPenaltyCalculationAndApplicationShouldWorkCorrectly() {
        // Above or equal to 500 kWh commitment -> zero penalty
        assertEquals(0.0, bakery.calculateCommitmentPenalty(500.0), EPSILON);
        assertEquals(0.0, bakery.calculateCommitmentPenalty(650.0), EPSILON);
        assertEquals(0.0, bakery.applyMonthlyCommitmentPenalty(550.0), EPSILON);
        assertEquals(1000.0, bakery.getBalance(), EPSILON);

        // 300 kWh actual -> 200 kWh shortfall * 0.05 EUR/kWh = 10.0 EUR penalty
        assertEquals(10.0, bakery.calculateCommitmentPenalty(300.0), EPSILON);
        double debited = bakery.applyMonthlyCommitmentPenalty(300.0);
        assertEquals(10.0, debited, EPSILON);
        assertEquals(990.0, bakery.getBalance(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> bakery.calculateCommitmentPenalty(-5.0));
        assertTrue(bakery.toString().contains("PROFESSIONAL"));
    }
}
