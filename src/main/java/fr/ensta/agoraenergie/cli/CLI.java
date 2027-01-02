package fr.ensta.agoraenergie.cli;

import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.MarketException;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.pricing.AuctionPricing;
import fr.ensta.agoraenergie.market.pricing.DynamicPricing;
import fr.ensta.agoraenergie.market.pricing.FixedPricing;
import fr.ensta.agoraenergie.model.contract.CommunityContract;
import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.FixedContract;
import fr.ensta.agoraenergie.model.contract.VariableContract;
import fr.ensta.agoraenergie.model.equipment.ElectricVehicleV2G;
import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.equipment.HomeBattery;
import fr.ensta.agoraenergie.model.equipment.SolarPanel;
import fr.ensta.agoraenergie.model.equipment.WashingMachine;
import fr.ensta.agoraenergie.model.equipment.WaterHeater;
import fr.ensta.agoraenergie.model.equipment.WindTurbine;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.member.ProfessionalProsumer;
import fr.ensta.agoraenergie.model.member.ResidentialProsumer;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import fr.ensta.agoraenergie.service.CommunityManager;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Scanner;

/**
 * Interactive console interface (CLI) for validating the unified AGORA-ENERGIE domain logic.
 *
 * <p>Allows creating real residential/professional community members with fixed, variable,
 * or community contracts, attaching all energy equipment types, configuring weather conditions
 * and market pricing strategies, executing simulation steps, submitting manual peer-to-peer
 * market offers, and inspecting balances, histories, alerts, and KPIs.</p>
 */
public class CLI {

    /** Community simulation manager backing this CLI session. */
    private final CommunityManager manager;

    /** Input scanner used to read commands and parameters. */
    private final Scanner scanner;

    /** Output stream used to render menus and reports. */
    private final PrintStream out;

    /**
     * Creates a new CLI bound to the specified {@link CommunityManager}, input scanner, and output stream.
     *
     * @param manager simulation manager (non-null)
     * @param scanner input scanner (non-null)
     * @param out     output stream (non-null)
     * @throws IllegalArgumentException if any argument is null
     */
    public CLI(CommunityManager manager, Scanner scanner, PrintStream out) {
        if (manager == null || scanner == null || out == null) {
            throw new IllegalArgumentException("Manager, scanner, and output stream must not be null.");
        }
        this.manager = manager;
        this.scanner = scanner;
        this.out = out;
    }

    /**
     * Application entry point launching an interactive AGORA-ENERGIE CLI session.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        NetworkZone zone = new NetworkZone("ZONE-LOCAL-1");
        zone.updateEnvironment(0.75, 6.5, 20.0);
        CommunityManager manager = new CommunityManager(
                zone, LocalDateTime.of(2026, 6, 1, 8, 0), Duration.ofHours(1));
        try (Scanner scanner = new Scanner(System.in)) {
            CLI cli = new CLI(manager, scanner, System.out);
            cli.run();
        }
    }

    /**
     * Starts the interactive command loop until the user chooses to exit or input ends.
     */
    public void run() {
        out.println("=== AGORA-ENERGIE CLI Simulator ===");
        boolean running = true;
        while (running) {
            printMenu();
            if (!scanner.hasNextLine()) {
                break;
            }
            String choice = scanner.nextLine().trim();
            switch (choice) {
                case "1" -> handleCreateMember();
                case "2" -> handleAddEquipment();
                case "3" -> handleUpdateEnvironment();
                case "4" -> handleRunSimulation();
                case "5" -> handleSubmitOffer();
                case "6" -> handleInspectMembers();
                case "7" -> handleInspectMarketAndKpis();
                case "8" -> handleSwitchPricingStrategy();
                case "0" -> {
                    out.println("Exiting AGORA-ENERGIE CLI. Goodbye!");
                    running = false;
                }
                default -> out.println("Invalid option. Please choose a number between 0 and 8.");
            }
        }
    }

    private void printMenu() {
        out.println();
        out.println("Current time: " + manager.getCurrentTime()
                + " | Step: " + manager.getTimeStep().toHours() + "h"
                + " | Pricing: " + manager.getMarketService().getPricingStrategyName());
        out.println("1. Create community member");
        out.println("2. Add equipment to member");
        out.println("3. Update network environmental conditions");
        out.println("4. Run simulation step(s)");
        out.println("5. Submit manual P2P market offer");
        out.println("6. View member balances, equipment & histories");
        out.println("7. View market, alerts, KPIs & neighbor suggestions");
        out.println("8. Change market pricing strategy");
        out.println("0. Exit");
        out.print("Select option: ");
    }

    private void handleCreateMember() {
        out.print("Member type [1] Residential [2] Professional: ");
        String memberType = readLineTrimmed();
        out.print("Member ID: ");
        String memberId = readLineTrimmed();
        out.print("Member name: ");
        String memberName = readLineTrimmed();
        out.print("Address: ");
        String address = readLineTrimmed();
        out.print("Network position (km): ");
        Double positionKm = readDouble();
        out.print("Initial balance (EUR): ");
        Double balance = readDouble();
        out.print("Contract type [1] Fixed [2] Variable [3] Community: ");
        String contractType = readLineTrimmed();
        out.print("Unit/base buy price (EUR/kWh, e.g. 0.25): ");
        Double buyPrice = readDouble();
        out.print("Feed-in sell price (EUR/kWh, e.g. 0.10): ");
        Double sellPrice = readDouble();
        if (positionKm == null || balance == null || buyPrice == null || sellPrice == null) {
            out.println("Error: invalid numeric input.");
            return;
        }
        try {
            LocalDate start = manager.getCurrentTime().toLocalDate().minusDays(1);
            LocalDate end = start.plusYears(1);
            Contract contract = switch (contractType) {
                case "1" -> new FixedContract("CTR-" + memberId, start, end, 10.0, buyPrice, sellPrice);
                case "2" -> new VariableContract(
                        "CTR-" + memberId, start, end, 12.0, buyPrice, Math.max(0.01, buyPrice * 0.6), 0.5);
                case "3" -> new CommunityContract(
                        "CTR-" + memberId, start, end, 8.0, buyPrice, 0.15, sellPrice, 0.02);
                default -> throw new IllegalArgumentException("Unknown contract type: " + contractType);
            };
            CommunityMember member = switch (memberType) {
                case "1" -> new ResidentialProsumer(
                        memberId, memberName, address, positionKm, balance, contract, 3, true, false);
                case "2" -> new ProfessionalProsumer(
                        memberId, memberName, address, positionKm, balance, contract,
                        "SIRET-" + memberId, 200.0, 0.05);
                default -> throw new IllegalArgumentException("Unknown member type: " + memberType);
            };
            manager.addMember(member);
            out.println("Member '" + memberId + "' (" + member.getMemberType() + ") created successfully.");
        } catch (IllegalArgumentException ex) {
            out.println("Error creating member: " + ex.getMessage());
        }
    }

    private void handleAddEquipment() {
        out.print("Target Member ID: ");
        String memberId = readLineTrimmed();
        Optional<CommunityMember> memberOpt = manager.findMemberById(memberId);
        if (memberOpt.isEmpty()) {
            out.println("Member not found: " + memberId);
            return;
        }
        CommunityMember member = memberOpt.get();
        out.println("Equipment type: [1] SolarPanel [2] WindTurbine [3] HomeBattery "
                + "[4] ElectricVehicleV2G [5] WashingMachine [6] WaterHeater");
        out.print("Choose type: ");
        String type = readLineTrimmed();
        out.print("Equipment ID: ");
        String eqId = readLineTrimmed();
        out.print("Equipment name: ");
        String eqName = readLineTrimmed();

        try {
            Equipment created = switch (type) {
                case "1" -> {
                    out.print("Surface area (m2): ");
                    Double area = readDouble();
                    out.print("Efficiency (0-1, e.g. 0.20): ");
                    Double eff = readDouble();
                    yield new SolarPanel(eqId, eqName, manager.getNetworkZone(),
                            requireNumber(area), requireNumber(eff));
                }
                case "2" -> {
                    out.print("Rated power (kW): ");
                    Double rated = readDouble();
                    yield new WindTurbine(eqId, eqName, manager.getNetworkZone(), requireNumber(rated));
                }
                case "3" -> {
                    out.print("Nominal capacity (kWh): ");
                    Double cap = readDouble();
                    out.print("Initial stored energy (kWh): ");
                    Double initial = readDouble();
                    out.print("Max charge/discharge power (kW): ");
                    Double power = readDouble();
                    yield new HomeBattery(eqId, eqName, manager.getNetworkZone(),
                            requireNumber(cap), requireNumber(initial), requireNumber(power));
                }
                case "4" -> {
                    out.print("Battery capacity (kWh): ");
                    Double cap = readDouble();
                    out.print("Initial stored energy (kWh): ");
                    Double initial = readDouble();
                    out.print("Max charge power (kW): ");
                    Double charge = readDouble();
                    out.print("Max V2G discharge power (kW): ");
                    Double discharge = readDouble();
                    yield new ElectricVehicleV2G(eqId, eqName, manager.getNetworkZone(),
                            requireNumber(cap), requireNumber(initial),
                            requireNumber(charge), requireNumber(discharge));
                }
                case "5" -> {
                    out.print("Nominal power (kW): ");
                    Double power = readDouble();
                    out.print("Max acceptable price (EUR/kWh): ");
                    Double maxPrice = readDouble();
                    yield new WashingMachine(eqId, eqName, manager.getNetworkZone(),
                            requireNumber(power), requireNumber(maxPrice));
                }
                case "6" -> {
                    out.print("Nominal power (kW): ");
                    Double power = readDouble();
                    out.print("Max acceptable price (EUR/kWh): ");
                    Double maxPrice = readDouble();
                    out.print("Tank capacity (L): ");
                    Double liters = readDouble();
                    yield new WaterHeater(eqId, eqName, manager.getNetworkZone(),
                            requireNumber(power), requireNumber(maxPrice), 2,
                            requireNumber(liters), 35.0, 55.0);
                }
                default -> throw new IllegalArgumentException("Unknown equipment type: " + type);
            };
            member.addEquipment(created);
            out.println("Equipment '" + eqId + "' attached to member '" + memberId + "'.");
        } catch (IllegalArgumentException ex) {
            out.println("Error adding equipment: " + ex.getMessage());
        }
    }

    private void handleUpdateEnvironment() {
        out.print("Sunlight irradiance (kW/m2): ");
        Double sunlight = readDouble();
        out.print("Wind speed (m/s): ");
        Double wind = readDouble();
        out.print("Ambient temperature (C): ");
        Double temp = readDouble();
        if (sunlight == null || wind == null || temp == null) {
            out.println("Error: invalid numeric input.");
            return;
        }
        try {
            manager.getNetworkZone().updateEnvironment(sunlight, wind, temp);
            out.printf(Locale.ROOT,
                    "Environment updated: sunlight=%.2f kW/m2, wind=%.2f m/s, temp=%.1f C%n",
                    sunlight, wind, temp);
        } catch (IllegalArgumentException ex) {
            out.println("Error updating environment: " + ex.getMessage());
        }
    }

    private void handleRunSimulation() {
        out.print("Number of steps to simulate: ");
        Integer steps = readInt();
        if (steps == null || steps < 1) {
            out.println("Error: steps must be a positive integer.");
            return;
        }
        List<CommunityManager.SimulationStepReport> reports = manager.runSimulation(steps);
        for (CommunityManager.SimulationStepReport report : reports) {
            out.printf(Locale.ROOT,
                    "[%s] Produced=%.2f kWh | Consumed=%.2f kWh | P2P=%.2f kWh (%d tx) | GridIn=%.2f | GridOut=%.2f%n",
                    report.timestamp(),
                    report.totalProducedKwh(),
                    report.totalConsumedKwh(),
                    report.localTradedKwh(),
                    report.transactionsCount(),
                    report.gridImportedKwh(),
                    report.gridExportedKwh());
        }
    }

    private void handleSubmitOffer() {
        out.print("Member ID: ");
        String memberId = readLineTrimmed();
        if (manager.findMemberById(memberId).isEmpty()) {
            out.println("Member not found: " + memberId);
            return;
        }
        out.print("Offer type (BUY/SELL): ");
        String typeRaw = readLineTrimmed().toUpperCase(Locale.ROOT);
        out.print("Quantity (kWh): ");
        Double qty = readDouble();
        out.print("Limit price (EUR/kWh): ");
        Double price = readDouble();
        if (qty == null || price == null) {
            out.println("Error: invalid numeric input.");
            return;
        }
        try {
            OfferType offerType = OfferType.valueOf(typeRaw);
            OfferDTO created = manager.submitManualOffer(memberId, offerType, qty, price);
            out.println("Offer '" + created.getId() + "' submitted to market.");
        } catch (IllegalArgumentException | MarketException ex) {
            out.println("Offer rejected: " + ex.getMessage());
        }
    }

    private void handleInspectMembers() {
        List<CommunityMember> members = manager.getMembers();
        if (members.isEmpty()) {
            out.println("No community members registered yet.");
            return;
        }
        for (CommunityMember member : members) {
            out.printf(Locale.ROOT,
                    "Member %s (%s) | Balance=%.2f EUR | Savings=%.2f EUR | Contract=%s | Equipments=%d | ProdSteps=%d | ConsSteps=%d%n",
                    member.getId(),
                    member.getMemberType(),
                    member.getBalance(),
                    manager.getMemberSavings(member.getId()),
                    member.getContract().getContractType(),
                    member.getEquipments().size(),
                    member.getProductionHistory().size(),
                    member.getConsumptionHistory().size());
        }
    }

    private void handleInspectMarketAndKpis() {
        out.printf(Locale.ROOT,
                "KPIs -> Collective Self-Consumption=%.1f%% | Community Savings=%.2f EUR | TotalProd=%.2f kWh | TotalCons=%.2f kWh%n",
                manager.getCollectiveSelfConsumptionRate() * 100.0,
                manager.getTotalCommunitySavings(),
                manager.getTotalProducedKwh(),
                manager.getTotalConsumedKwh());
        out.println("Pricing strategy: " + manager.getMarketService().getPricingStrategyDescription());
        out.println("Pending offers: " + manager.getMarketService().getActiveOffers().size());
        List<TransactionDTO> txs = manager.getTransactionHistory();
        out.println("Recorded transactions: " + txs.size());
        for (TransactionDTO tx : txs) {
            out.println("  TX " + tx);
        }
        List<String> alerts = manager.getAlertHistory();
        out.println("Network alerts: " + alerts.size());
        for (String alert : alerts) {
            out.println("  ALERT: " + alert);
        }
    }

    private void handleSwitchPricingStrategy() {
        out.println("Pricing strategy: [1] Fixed (0.16 EUR/kWh) [2] Auction (midpoint) [3] Dynamic");
        out.print("Choose strategy: ");
        String choice = readLineTrimmed();
        switch (choice) {
            case "1" -> {
                manager.setPricingStrategy(new FixedPricing(new BigDecimal("0.16")));
                out.println("Switched to FixedPricing.");
            }
            case "2" -> {
                manager.setPricingStrategy(new AuctionPricing(new BigDecimal("0.5")));
                out.println("Switched to AuctionPricing.");
            }
            case "3" -> {
                manager.setPricingStrategy(new DynamicPricing(
                        new BigDecimal("0.18"), new BigDecimal("0.5"),
                        new BigDecimal("0.10"), new BigDecimal("0.30")));
                out.println("Switched to DynamicPricing.");
            }
            default -> out.println("Unknown pricing strategy choice: " + choice);
        }
    }

    private String readLineTrimmed() {
        return scanner.hasNextLine() ? scanner.nextLine().trim() : "";
    }

    private Double readDouble() {
        String raw = readLineTrimmed();
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Integer readInt() {
        String raw = readLineTrimmed();
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static double requireNumber(Double value) {
        if (value == null) {
            throw new IllegalArgumentException("Invalid numeric value.");
        }
        return value;
    }
}
