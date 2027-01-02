package fr.ensta.agoraenergie.model.network;

import fr.ensta.agoraenergie.model.contract.CommunityContract;
import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.VariableContract;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.member.ProfessionalProsumer;
import fr.ensta.agoraenergie.model.member.ResidentialProsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests covering interactions across {@link NetworkZone}, {@link CommunityMember}
 * subclasses, and {@link Contract} subclasses.
 */
class NetworkZoneMemberIntegrationTest {

    private static final double EPSILON = 1e-6;
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    private NetworkZone zone;
    private ResidentialProsumer residential;
    private ProfessionalProsumer professional;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-ECO-DISTRICT", 200.0, 0.02);
        Contract communityContract = new CommunityContract(
                "CTR-COM-10", START, END, 8.0, 0.20, 0.15, 0.10, 0.02);
        Contract variableContract = new VariableContract(
                "CTR-VAR-20", START, END, 30.0, 0.26, 0.14, 0.50);

        residential = new ResidentialProsumer(
                "RES-10", "Villa Solaire", "4 Rue Verte", 1.0, 80.0,
                communityContract, 3, true, true);
        professional = new ProfessionalProsumer(
                "PRO-20", "Copropriete Horizon", "22 Boulevard Est", 3.5, 600.0,
                variableContract, "SIRET-90011223344556", 300.0, 0.04);
    }

    @Test
    void zoneShouldManageConnectedMembersAndComputeDistancesFromFeederPositions() {
        zone.addMember(residential);
        zone.addMember(professional);

        List<CommunityMember> members = zone.getMembers();
        assertEquals(2, members.size());
        assertTrue(zone.hasMember("RES-10"));
        assertTrue(zone.hasMember("PRO-20"));
        assertFalse(zone.hasMember(null));
        assertThrows(UnsupportedOperationException.class, () -> members.add(residential));
        assertThrows(IllegalArgumentException.class, () -> zone.addMember(null));
        assertThrows(IllegalArgumentException.class, () -> zone.addMember(residential));

        // Distance derived from feeder positions: |3.5 - 1.0| = 2.5 km
        assertEquals(2.5, zone.getDistance(residential, professional), EPSILON);
        assertEquals(2.5, zone.getDistance("RES-10", "PRO-20"), EPSILON);
        assertEquals(0.0, zone.getDistance(residential, residential), EPSILON);

        // Explicit link distance overrides feeder position difference symmetrically
        zone.setDistance(residential, professional, 4.0);
        assertEquals(4.0, zone.getDistance(residential, professional), EPSILON);
        assertEquals(4.0, zone.getDistance(professional, residential), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> zone.setDistance(null, professional, 2.0));
        assertThrows(IllegalArgumentException.class, () -> zone.getDistance(residential, null));

        assertTrue(zone.removeMember("PRO-20"));
        assertFalse(zone.removeMember("PRO-20"));
        assertFalse(zone.removeMember(null));
        assertEquals(1, zone.getMembers().size());
    }

    @Test
    void localEnergyTransferShouldApplyLineLossesTransitCapAndContractBilling() {
        zone.addMember(residential);
        zone.addMember(professional);
        LocalDateTime peakHour = LocalDateTime.of(2026, 7, 15, 14, 0);

        // Residential injects 20 kWh into local grid over 2.5 km (5% line loss -> 19 kWh delivered)
        double grossInjection = 20.0;
        double distanceKm = zone.getDistance(residential, professional);
        double netDelivered = zone.calculateNetDeliveredEnergy(grossInjection, distanceKm);
        assertEquals(19.0, netDelivered, EPSILON);

        zone.allocateTransit(grossInjection);
        assertEquals(20.0, zone.getCurrentTransitLoadKwh(), EPSILON);

        // Seller earns community feed-in credit (0.10 + 0.02 = 0.12 EUR/kWh -> 2.40 EUR)
        double sellerCredit = residential.creditProduction(grossInjection, peakHour);
        assertEquals(2.40, sellerCredit, EPSILON);
        assertEquals(82.40, residential.getBalance(), EPSILON);

        // Buyer pays variable peak price (0.26 EUR/kWh) for 19 kWh net delivered -> 4.94 EUR
        double buyerCost = professional.billConsumption(netDelivered, peakHour);
        assertEquals(4.94, buyerCost, EPSILON);
        assertEquals(595.06, professional.getBalance(), EPSILON);
    }
}
