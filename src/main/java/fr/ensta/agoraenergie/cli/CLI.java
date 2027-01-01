package fr.ensta.agoraenergie.cli;

import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.equipment.ElectricVehicleV2G;
import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.equipment.HomeBattery;
import fr.ensta.agoraenergie.model.equipment.SolarPanel;
import fr.ensta.agoraenergie.model.equipment.WashingMachine;
import fr.ensta.agoraenergie.model.equipment.WaterHeater;
import fr.ensta.agoraenergie.model.equipment.WindTurbine;
import fr.ensta.agoraenergie.model.exception.ExpiredContractException;
import fr.ensta.agoraenergie.model.exception.InvalidOfferException;
import fr.ensta.agoraenergie.model.market.EnergyMarket;
import fr.ensta.agoraenergie.model.market.Offer;
import fr.ensta.agoraenergie.model.market.OfferType;
import fr.ensta.agoraenergie.model.market.Transaction;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import fr.ensta.agoraenergie.service.CommunityManager;

import java.io.PrintStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Scanner;

/**
 * Interactive console interface (CLI) for validating the AGORA-ENERGIE business logic.
 *
 * <p>Allows creating community members and attaching energy equipment, configuring weather
 * conditions and simulation step granularity, executing simulation steps, submitting manual
 * peer-to-peer market offers, and inspecting balances, histories, alerts, and KPIs.</p>
 */
public class CLI {

    /** Community simulation manager backing this CLI session. */
    private final CommunityManager manager;

    /** Input scanner used to read commands and parameters. */
    private final Scanner scanner;

    /** Output stream used to render menus and reports. */
    private final PrintStream out;

    /** Counter used to generate unique manual offer identifiers. */
    private int manualOfferCounter;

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
        this.manualOfferCounter = 1;
    }

    /**
     * Application entry point launching an interactive AGORA-ENERGIE CLI session.
     *
     * @param args command-line arguments (unused)
     */
    public static void main(String[] args) {
        NetworkZone zone = new NetworkZone("ZONE-LOCAL-1");
        zone.updateEnvironment(0.75, 6.5, 20.0);
        EnergyMarket market = new EnergyMarket();
        CommunityManager manager = new CommunityManager(
                zone, market, LocalDateTime.of(2026, 6, 1, 8, 0), Duration.ofHours(1));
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
                case "0" -> {
                    out.println("Exiting AGORA-ENERGIE CLI. Goodbye!");
                    running = false;
                }
                default -> out.println("Invalid option. Please choose a number between 0 and 7.");
            }
        }
    }

    private void printMenu() {
        out.println();
        out.println("Current time: " + manager.getCurrentTime()
                + " | Step: " + manager.getTimeStep().toHours() + "h");
        out.println("1. Create community member");
        out.println("2. Add equipment to member");
        out.println("3. Update network environmental conditions");
        out.println("4. Run simulation step(s)");
        out.println("5. Submit manual P2P market offer");
        out.println("6. View member balances, equipment & histories");
        out.println("7. View market, alerts, KPIs & neighbor suggestions");
        out.println("0. Exit");
        out.print("Select option: ");
    }

    private void handleCreateMember() {
        out.print("Member ID: ");
        String memberId = readLineTrimmed();
        out.print("Initial balance (EUR): ");
        Double balance = readDouble();
        out.print("Grid buy price (EUR/kWh, e.g. 0.25): ");
        Double buyPrice = readDouble();
        out.print("Grid sell price (EUR/kWh, e.g. 0.10): ");
        Double sellPrice = readDouble();
        if (balance == null || buyPrice == null || sellPrice == null) {
            out.println("Error: invalid numeric input.");
            return;
        }
        try {
            Contract contract = new CliStandardContract("CTR-" + memberId, buyPrice, sellPrice);
            CommunityMember member = new CliCommunityMember(memberId, balance, contract);
            manager.addMember(member);
            out.println("Member '" + memberId + "' created successfully.");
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
        manager.getNetworkZone().updateEnvironment(sunlight, wind, temp);
        out.printf(Locale.ROOT,
                "Environment updated: sunlight=%.2f kW/m2, wind=%.2f m/s, temp=%.1f C%n",
                sunlight, wind, temp);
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
        Optional<CommunityMember> memberOpt = manager.findMemberById(memberId);
        if (memberOpt.isEmpty()) {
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
            String offerId = "CLI-OFFER-" + (manualOfferCounter++);
            Offer offer = new Offer(offerId, memberOpt.get(), offerType, qty, price, manager.getCurrentTime());
            manager.getEnergyMarket().submitOffer(offer);
            memberOpt.get().proposeOffer(offer);
            out.println("Offer '" + offerId + "' submitted to market.");
        } catch (IllegalArgumentException | InvalidOfferException | ExpiredContractException ex) {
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
                    "Member %s | Balance=%.2f EUR | Savings=%.2f EUR | Equipments=%d | ProdSteps=%d | ConsSteps=%d%n",
                    member.getId(),
                    member.getBalance(),
                    manager.getMemberSavings(member.getId()),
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
        out.println("Pending offers: " + manager.getEnergyMarket().getOrderBook().size());
        List<Transaction> txs = manager.getTransactionHistory();
        out.println("Executed transactions: " + txs.size());
        for (Transaction tx : txs) {
            out.printf(Locale.ROOT, "  TX %s -> %s : %.2f kWh @ %.3f EUR/kWh (%s)%n",
                    tx.getSeller().getId(), tx.getBuyer().getId(),
                    tx.getQuantity(), tx.getUnitPrice(), tx.getStatus());
        }
        List<String> alerts = manager.getAlertHistory();
        out.println("Network alerts: " + alerts.size());
        for (String alert : alerts) {
            out.println("  ALERT: " + alert);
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

    private static final class CliStandardContract extends Contract {

        private CliStandardContract(String id, double gridBuyPrice, double gridSellPrice) {
            super(id, gridBuyPrice, gridSellPrice, null);
        }
    }

    private static final class CliCommunityMember extends CommunityMember {

        private CliCommunityMember(String id, double initialBalance, Contract contract) {
            super(id, initialBalance, contract);
        }
    }
}
