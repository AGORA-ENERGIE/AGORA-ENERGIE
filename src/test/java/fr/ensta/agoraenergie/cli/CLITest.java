package fr.ensta.agoraenergie.cli;

import fr.ensta.agoraenergie.model.network.NetworkZone;
import fr.ensta.agoraenergie.service.CommunityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the interactive console interface {@link CLI}.
 */
class CLITest {

    private NetworkZone zone;
    private CommunityManager manager;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-CLI");
        manager = new CommunityManager(zone, LocalDateTime.of(2026, 6, 1, 10, 0));
    }

    @Test
    void constructorShouldRejectNullDependencies() {
        PrintStream out = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        Scanner scanner = new Scanner("");

        assertThrows(IllegalArgumentException.class, () -> new CLI(null, scanner, out));
        assertThrows(IllegalArgumentException.class, () -> new CLI(manager, null, out));
        assertThrows(IllegalArgumentException.class, () -> new CLI(manager, scanner, null));
    }

    @Test
    void fullCliWorkflowShouldCreateRealMembersEquipmentsSwitchPricingRunSimAndReportKpis() {
        String scriptedInput = String.join(System.lineSeparator(),
                // 1. Create residential producer member M1 with FixedContract
                "1", "1", "M1", "Dupont House", "10 Rue Verte", "1.0", "100", "1", "0.25", "0.10",
                // 1. Create professional consumer member M2 with CommunityContract
                "1", "2", "M2", "Bakery Pro", "20 Ave Nord", "2.5", "300", "3", "0.25", "0.10",
                // 2. Add SolarPanel to M1
                "2", "M1", "1", "SP1", "RoofPV", "25", "0.20",
                // 2. Add WindTurbine to M1
                "2", "M1", "2", "WT1", "MiniWind", "5",
                // 2. Add HomeBattery to M1
                "2", "M1", "3", "BAT1", "Battery", "10", "2", "4",
                // 2. Add ElectricVehicleV2G to M2
                "2", "M2", "4", "EV1", "Car", "50", "20", "7", "5",
                // 2. Add WashingMachine to M2
                "2", "M2", "5", "WM1", "Washer", "2", "0.30",
                // 2. Add WaterHeater to M2
                "2", "M2", "6", "WH1", "Heater", "2", "0.30", "150",
                // 3. Update environment
                "3", "0.90", "8.0", "21.0",
                // 8. Switch pricing strategy to Fixed, then Dynamic, then Auction
                "8", "1",
                "8", "3",
                "8", "2",
                // 4. Run 1 simulation step
                "4", "1",
                // 5. Submit manual SELL offer for M1
                "5", "M1", "SELL", "2.0", "0.15",
                // 6. Inspect members
                "6",
                // 7. Inspect market and KPIs
                "7",
                // 0. Exit
                "0"
        ) + System.lineSeparator();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CLI cli = new CLI(manager, new Scanner(scriptedInput),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.run();
        String output = buffer.toString(StandardCharsets.UTF_8);

        assertEquals(2, manager.getMembers().size());
        assertEquals(3, manager.findMemberById("M1").orElseThrow().getEquipments().size());
        assertEquals(3, manager.findMemberById("M2").orElseThrow().getEquipments().size());
        assertEquals(1, manager.getStepHistory().size());
        assertTrue(output.contains("Member 'M1' (RESIDENTIAL) created successfully."));
        assertTrue(output.contains("Member 'M2' (PROFESSIONAL) created successfully."));
        assertTrue(output.contains("Equipment 'SP1' attached to member 'M1'."));
        assertTrue(output.contains("Environment updated:"));
        assertTrue(output.contains("Switched to FixedPricing."));
        assertTrue(output.contains("Switched to DynamicPricing."));
        assertTrue(output.contains("Switched to AuctionPricing."));
        assertTrue(output.contains("submitted to market."));
        assertTrue(output.contains("KPIs -> Collective Self-Consumption="));
        assertTrue(output.contains("Exiting AGORA-ENERGIE CLI."));
    }

    @Test
    void cliShouldHandleInvalidMenuChoicesAndMalformedInputsGracefully() {
        String scriptedInput = String.join(System.lineSeparator(),
                "99",
                "6", // no members yet
                "1", "1", "M1", "House", "Addr", "1.0", "abc", "1", "0.25", "0.10", // invalid balance
                "2", "UNKNOWN", // missing member
                "3", "bad", "5", "20", // invalid weather
                "4", "0", // invalid step count
                "5", "UNKNOWN", // offer for missing member
                "8", "9", // invalid pricing strategy
                "0"
        ) + System.lineSeparator();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        CLI cli = new CLI(manager, new Scanner(scriptedInput),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));

        cli.run();
        String output = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(output.contains("Invalid option."));
        assertTrue(output.contains("No community members registered yet."));
        assertTrue(output.contains("Error: invalid numeric input."));
        assertTrue(output.contains("Member not found: UNKNOWN"));
        assertTrue(output.contains("Error: steps must be a positive integer."));
        assertTrue(output.contains("Unknown pricing strategy choice: 9"));
    }
}
