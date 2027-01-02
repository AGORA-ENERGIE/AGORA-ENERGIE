package fr.ensta.agoraenergie.service;

import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.equipment.HomeBattery;
import fr.ensta.agoraenergie.model.equipment.LoadProductionUnit;
import fr.ensta.agoraenergie.model.equipment.LoadUnit;
import fr.ensta.agoraenergie.model.equipment.ProductionUnit;
import fr.ensta.agoraenergie.model.equipment.ProgrammableAppliance;
import fr.ensta.agoraenergie.model.equipment.StorageUnit;
import fr.ensta.agoraenergie.model.exception.ExpiredContractException;
import fr.ensta.agoraenergie.model.exception.GridCapacityException;
import fr.ensta.agoraenergie.model.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.model.exception.InvalidOfferException;
import fr.ensta.agoraenergie.model.interfaces.Consumer;
import fr.ensta.agoraenergie.model.interfaces.Producer;
import fr.ensta.agoraenergie.model.interfaces.Storable;
import fr.ensta.agoraenergie.model.market.EnergyMarket;
import fr.ensta.agoraenergie.model.market.Offer;
import fr.ensta.agoraenergie.model.market.OfferType;
import fr.ensta.agoraenergie.model.market.Transaction;
import fr.ensta.agoraenergie.model.market.TransactionStatus;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Central orchestrator of the local energy community simulation.
 *
 * <p>Coordinates {@link CommunityMember} equipment operation across configurable time steps
 * (hourly or daily), interacts with {@link NetworkZone} and {@link EnergyMarket}, settles
 * residual public-grid exchanges, computes community KPIs (collective self-consumption rate
 * and financial savings), and recommends the best neighbor to absorb surplus or cover deficits.</p>
 */
public class CommunityManager {

    /**
     * Immutable summary of one executed simulation step.
     *
     * @param timestamp         simulation timestamp of the step
     * @param totalProducedKwh  aggregate community energy produced in kWh
     * @param totalConsumedKwh  aggregate community energy consumed in kWh
     * @param localTradedKwh    total P2P energy traded on the community market in kWh
     * @param transactionsCount number of executed P2P transactions during the step
     * @param gridImportedKwh   residual energy bought from the public grid in kWh
     * @param gridExportedKwh   residual energy exported to the public grid in kWh
     */
    public record SimulationStepReport(
            LocalDateTime timestamp,
            double totalProducedKwh,
            double totalConsumedKwh,
            double localTradedKwh,
            int transactionsCount,
            double gridImportedKwh,
            double gridExportedKwh) {
    }

    /** Floating-point tolerance to ignore negligible residual energy quantities. */
    private static final double ENERGY_EPSILON = 1e-6;

    /** Shared local electrical network zone. */
    private final NetworkZone networkZone;

    /** Peer-to-peer internal energy market. */
    private final EnergyMarket energyMarket;

    /** Registered community members indexed by member ID for fast lookup and insertion order. */
    private final Map<String, CommunityMember> membersById;

    /** Cumulative financial savings in EUR indexed by member ID. */
    private final Map<String, Double> savingsByMemberId;

    /** Chronological log of simulation step summaries. */
    private final List<SimulationStepReport> stepHistory;

    /** Monotonic counter for generating unique automatic offer IDs. */
    private final AtomicLong offerSequence;

    /** Current simulation clock timestamp. */
    private LocalDateTime currentTime;

    /** Configurable duration of each simulation step (e.g., 1 hour or 1 day). */
    private Duration timeStep;

    /** Cumulative energy produced across all steps in kWh. */
    private double totalProducedKwh;

    /** Cumulative energy consumed across all steps in kWh. */
    private double totalConsumedKwh;

    /** Cumulative locally self-consumed and P2P-traded renewable energy in kWh. */
    private double totalSelfConsumedKwh;

    /** Cumulative energy imported from the public grid in kWh. */
    private double totalGridImportedKwh;

    /** Cumulative energy exported to the public grid in kWh. */
    private double totalGridExportedKwh;

    /**
     * Creates a new {@code CommunityManager} orchestrating the given network zone and energy market.
     *
     * @param networkZone  shared local network zone (non-null)
     * @param energyMarket peer-to-peer energy market (non-null)
     * @param startTime    initial simulation timestamp (non-null)
     * @param timeStep     simulation step duration (non-null and strictly positive)
     * @throws IllegalArgumentException if any argument is null or {@code timeStep} is non-positive
     */
    public CommunityManager(
            NetworkZone networkZone,
            EnergyMarket energyMarket,
            LocalDateTime startTime,
            Duration timeStep) {
        if (networkZone == null || energyMarket == null || startTime == null) {
            throw new IllegalArgumentException("NetworkZone, EnergyMarket, and startTime must not be null.");
        }
        validateTimeStep(timeStep);
        this.networkZone = networkZone;
        this.energyMarket = energyMarket;
        this.currentTime = startTime;
        this.timeStep = timeStep;
        this.membersById = new LinkedHashMap<>();
        this.savingsByMemberId = new LinkedHashMap<>();
        this.stepHistory = new ArrayList<>();
        this.offerSequence = new AtomicLong(1L);
    }

    /**
     * Creates a new {@code CommunityManager} with a default one-hour simulation step.
     *
     * @param networkZone  shared local network zone (non-null)
     * @param energyMarket peer-to-peer energy market (non-null)
     * @param startTime    initial simulation timestamp (non-null)
     */
    public CommunityManager(NetworkZone networkZone, EnergyMarket energyMarket, LocalDateTime startTime) {
        this(networkZone, energyMarket, startTime, Duration.ofHours(1));
    }

    /**
     * Registers a new member into the energy community.
     *
     * @param member community member to add (non-null, unique ID)
     * @throws IllegalArgumentException if {@code member} is null or already registered
     */
    public void addMember(CommunityMember member) {
        if (member == null) {
            throw new IllegalArgumentException("Member must not be null.");
        }
        if (membersById.containsKey(member.getId())) {
            throw new IllegalArgumentException("Member with id '" + member.getId() + "' is already registered.");
        }
        membersById.put(member.getId(), member);
        savingsByMemberId.putIfAbsent(member.getId(), 0.0);
    }

    /**
     * Removes a member from the community by ID.
     *
     * @param memberId identifier of the member to remove
     * @return {@code true} if the member existed and was removed, {@code false} otherwise
     */
    public boolean removeMember(String memberId) {
        if (memberId == null) {
            return false;
        }
        return membersById.remove(memberId) != null;
    }

    /**
     * Finds a registered member by ID.
     *
     * @param memberId member identifier
     * @return an {@link Optional} containing the member if found
     */
    public Optional<CommunityMember> findMemberById(String memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(membersById.get(memberId));
    }

    /**
     * Returns an immutable list of all currently registered community members.
     *
     * @return unmodifiable list of members
     */
    public List<CommunityMember> getMembers() {
        return List.copyOf(membersById.values());
    }

    /**
     * Returns the hosting network zone.
     *
     * @return network zone
     */
    public NetworkZone getNetworkZone() {
        return networkZone;
    }

    /**
     * Returns the peer-to-peer energy market.
     *
     * @return energy market
     */
    public EnergyMarket getEnergyMarket() {
        return energyMarket;
    }

    /**
     * Returns the current simulation timestamp.
     *
     * @return current simulation time
     */
    public LocalDateTime getCurrentTime() {
        return currentTime;
    }

    /**
     * Returns the configured simulation step duration.
     *
     * @return step duration
     */
    public Duration getTimeStep() {
        return timeStep;
    }

    /**
     * Updates the simulation step duration (e.g., {@code Duration.ofHours(1)} or {@code Duration.ofDays(1)}).
     *
     * @param timeStep new step duration (non-null and strictly positive)
     * @throws IllegalArgumentException if {@code timeStep} is null or non-positive
     */
    public void setTimeStep(Duration timeStep) {
        validateTimeStep(timeStep);
        this.timeStep = timeStep;
    }

    /**
     * Executes a single simulation step at {@link #currentTime}, advancing the simulation clock
     * by {@link #timeStep} upon completion.
     *
     * @return immutable {@link SimulationStepReport} summarizing the step
     */
    public SimulationStepReport runSimulationStep() {
        LocalDateTime stepTime = currentTime;
        double marketRefPrice = energyMarket.getCurrentMarketPrice(stepTime);

        double stepProduced = 0.0;
        double stepConsumed = 0.0;
        Map<String, Double> residualSurplusByMember = new LinkedHashMap<>();
        Map<String, Double> residualDeficitByMember = new LinkedHashMap<>();

        for (CommunityMember member : membersById.values()) {
            double memberProduced = 0.0;
            double memberConsumed = 0.0;

            // 1. Defer price-sensitive programmable appliances if market price is too high
            for (Equipment equipment : member.getEquipments()) {
                if (equipment instanceof ProgrammableAppliance appliance) {
                    appliance.deferIfExpensive(marketRefPrice, stepTime.plus(timeStep));
                }
            }

            // 2. Collect dedicated production
            for (Equipment equipment : member.getEquipments()) {
                if (equipment instanceof ProductionUnit producer) {
                    memberProduced += producer.produceEnergy(stepTime);
                }
            }

            // 3. Collect load consumption (LoadUnit + EV charging)
            for (Equipment equipment : member.getEquipments()) {
                if (equipment instanceof LoadUnit load) {
                    memberConsumed += load.consumeEnergy(stepTime);
                } else if (equipment instanceof LoadProductionUnit bidirectional) {
                    memberConsumed += bidirectional.consumeEnergy(stepTime);
                }
            }

            // 4. Behind-the-meter self-consumption
            double directSelfConsumed = Math.min(memberProduced, memberConsumed);
            totalSelfConsumedKwh += directSelfConsumed;
            addMemberSavings(member, directSelfConsumed
                    * Math.max(0.0, member.getContract().getGridBuyPrice(stepTime)
                    - member.getContract().getGridSellPrice(stepTime)));

            double netBalance = memberProduced - memberConsumed;
            if (netBalance > ENERGY_EPSILON) {
                double remainingSurplus = storeSurplusInMemberStorage(member, netBalance);
                if (remainingSurplus > ENERGY_EPSILON) {
                    residualSurplusByMember.put(member.getId(), remainingSurplus);
                    submitAutomaticOffer(member, OfferType.SELL, remainingSurplus, stepTime);
                }
            } else if (netBalance < -ENERGY_EPSILON) {
                double deficit = -netBalance;
                double suppliedByStorage = dischargeMemberStorageAndV2g(member, deficit, stepTime);
                totalSelfConsumedKwh += suppliedByStorage;
                addMemberSavings(member, suppliedByStorage
                        * Math.max(0.0, member.getContract().getGridBuyPrice(stepTime)
                        - member.getContract().getGridSellPrice(stepTime)));
                double remainingDeficit = deficit - suppliedByStorage;
                if (remainingDeficit > ENERGY_EPSILON) {
                    residualDeficitByMember.put(member.getId(), remainingDeficit);
                    submitAutomaticOffer(member, OfferType.BUY, remainingDeficit, stepTime);
                }
            }

            member.recordProduction(stepTime, memberProduced);
            member.recordConsumption(stepTime, memberConsumed);
            stepProduced += memberProduced;
            stepConsumed += memberConsumed;
        }

        // 5. Match orders on the P2P energy market
        List<Transaction> executedTransactions = matchMarketOrders(stepTime);
        double localTraded = 0.0;
        for (Transaction tx : executedTransactions) {
            if (tx.getStatus() == TransactionStatus.EXECUTED) {
                double qty = tx.getQuantity();
                localTraded += qty;
                totalSelfConsumedKwh += qty;

                // Credit P2P savings vs public grid tariffs for both buyer and seller
                CommunityMember buyer = tx.getBuyer();
                CommunityMember seller = tx.getSeller();
                double buyerSaved = qty * Math.max(0.0, buyer.getContract().getGridBuyPrice(stepTime) - tx.getUnitPrice());
                double sellerSaved = qty * Math.max(0.0, tx.getUnitPrice() - seller.getContract().getGridSellPrice(stepTime));
                addMemberSavings(buyer, buyerSaved);
                addMemberSavings(seller, sellerSaved);

                // Deduct P2P traded volume from residual public-grid settlement
                residualDeficitByMember.computeIfPresent(buyer.getId(),
                        (id, val) -> Math.max(0.0, val - qty));
                residualSurplusByMember.computeIfPresent(seller.getId(),
                        (id, val) -> Math.max(0.0, val - qty));
            }
        }

        // 6. Settle residual unmatched energy with the public grid
        double stepGridImported = 0.0;
        for (Map.Entry<String, Double> entry : residualDeficitByMember.entrySet()) {
            double remainingDeficit = entry.getValue();
            if (remainingDeficit > ENERGY_EPSILON) {
                CommunityMember member = membersById.get(entry.getKey());
                double gridCost = remainingDeficit * member.getContract().getGridBuyPrice(stepTime);
                member.updateBalance(-gridCost);
                stepGridImported += remainingDeficit;
            }
        }

        double stepGridExported = 0.0;
        for (Map.Entry<String, Double> entry : residualSurplusByMember.entrySet()) {
            double remainingSurplus = entry.getValue();
            if (remainingSurplus > ENERGY_EPSILON) {
                CommunityMember member = membersById.get(entry.getKey());
                double gridRevenue = remainingSurplus * member.getContract().getGridSellPrice(stepTime);
                member.updateBalance(gridRevenue);
                stepGridExported += remainingSurplus;
            }
        }

        totalProducedKwh += stepProduced;
        totalConsumedKwh += stepConsumed;
        totalGridImportedKwh += stepGridImported;
        totalGridExportedKwh += stepGridExported;

        SimulationStepReport report = new SimulationStepReport(
                stepTime,
                stepProduced,
                stepConsumed,
                localTraded,
                executedTransactions.size(),
                stepGridImported,
                stepGridExported);
        stepHistory.add(report);
        currentTime = currentTime.plus(timeStep);
        return report;
    }

    /**
     * Runs multiple consecutive simulation steps.
     *
     * @param steps number of simulation steps to execute ({@code >= 1})
     * @return immutable list of step reports produced during this run
     * @throws IllegalArgumentException if {@code steps < 1}
     */
    public List<SimulationStepReport> runSimulation(int steps) {
        if (steps < 1) {
            throw new IllegalArgumentException("Number of simulation steps must be at least 1.");
        }
        List<SimulationStepReport> reports = new ArrayList<>(steps);
        for (int i = 0; i < steps; i++) {
            reports.add(runSimulationStep());
        }
        return List.copyOf(reports);
    }

    /**
     * Computes the collective self-consumption rate of the community as the fraction of locally
     * produced energy consumed within the community (directly or via P2P trades).
     *
     * @return self-consumption rate in {@code [0.0, 1.0]} (returns {@code 0.0} if no energy was produced)
     */
    public double getCollectiveSelfConsumptionRate() {
        if (totalProducedKwh <= ENERGY_EPSILON) {
            return 0.0;
        }
        return Math.min(1.0, totalSelfConsumedKwh / totalProducedKwh);
    }

    /**
     * Returns the cumulative financial savings achieved by the specified member in EUR.
     *
     * @param memberId member identifier
     * @return savings in EUR ({@code 0.0} if unknown)
     */
    public double getMemberSavings(String memberId) {
        if (memberId == null) {
            return 0.0;
        }
        return savingsByMemberId.getOrDefault(memberId, 0.0);
    }

    /**
     * Returns the aggregate financial savings achieved across the entire community in EUR.
     *
     * @return total community savings in EUR
     */
    public double getTotalCommunitySavings() {
        double total = 0.0;
        for (double savings : savingsByMemberId.values()) {
            total += savings;
        }
        return total;
    }

    /**
     * Returns the cumulative energy produced across the simulation in kWh.
     *
     * @return total produced energy in kWh
     */
    public double getTotalProducedKwh() {
        return totalProducedKwh;
    }

    /**
     * Returns the cumulative energy consumed across the simulation in kWh.
     *
     * @return total consumed energy in kWh
     */
    public double getTotalConsumedKwh() {
        return totalConsumedKwh;
    }

    /**
     * Returns the cumulative energy imported from the public grid in kWh.
     *
     * @return total grid import in kWh
     */
    public double getTotalGridImportedKwh() {
        return totalGridImportedKwh;
    }

    /**
     * Returns the cumulative energy exported to the public grid in kWh.
     *
     * @return total grid export in kWh
     */
    public double getTotalGridExportedKwh() {
        return totalGridExportedKwh;
    }

    /**
     * Returns an immutable view of all recorded P2P market transactions.
     *
     * @return transaction history
     */
    public List<Transaction> getTransactionHistory() {
        return energyMarket.getTransactions();
    }

    /**
     * Returns an immutable view of all alerts emitted in the network zone.
     *
     * @return alert history
     */
    public List<String> getAlertHistory() {
        return networkZone.getAlerts();
    }

    /**
     * Returns an immutable view of all executed simulation step reports.
     *
     * @return simulation step history
     */
    public List<SimulationStepReport> getStepHistory() {
        return List.copyOf(stepHistory);
    }

    /**
     * Suggests the most suitable community member to absorb an energy surplus from
     * {@code sourceMember}, ranking candidates by effective absorbable energy (available
     * storage headroom plus active load demand) after accounting for distance-based line losses.
     *
     * @param sourceMember member holding surplus energy (non-null)
     * @param surplusKwh   surplus energy to absorb in kWh ({@code > 0})
     * @return best candidate member, or {@link Optional#empty()} if no suitable neighbor exists
     * @throws IllegalArgumentException if {@code sourceMember} is null or {@code surplusKwh <= 0}
     */
    public Optional<CommunityMember> suggestBestMemberToAbsorbSurplus(
            CommunityMember sourceMember,
            double surplusKwh) {
        if (sourceMember == null) {
            throw new IllegalArgumentException("Source member must not be null.");
        }
        if (Double.isNaN(surplusKwh) || Double.isInfinite(surplusKwh) || surplusKwh <= 0.0) {
            throw new IllegalArgumentException("Surplus energy must be a finite positive number.");
        }
        return membersById.values().stream()
                .filter(candidate -> !candidate.getId().equals(sourceMember.getId()))
                .filter(candidate -> estimateAbsorptionCapacity(candidate) > ENERGY_EPSILON)
                .max(Comparator.comparingDouble(candidate -> scoreSurplusAbsorption(sourceMember, candidate, surplusKwh)));
    }

    /**
     * Suggests the most suitable community member to cover an energy deficit for
     * {@code targetMember}, ranking candidates by net deliverable energy (stored energy and
     * available production capacity) after accounting for distance-based line losses.
     *
     * @param targetMember member experiencing an energy deficit (non-null)
     * @param deficitKwh   energy deficit in kWh ({@code > 0})
     * @return best candidate member, or {@link Optional#empty()} if no suitable neighbor exists
     * @throws IllegalArgumentException if {@code targetMember} is null or {@code deficitKwh <= 0}
     */
    public Optional<CommunityMember> suggestBestMemberToCoverDeficit(
            CommunityMember targetMember,
            double deficitKwh) {
        if (targetMember == null) {
            throw new IllegalArgumentException("Target member must not be null.");
        }
        if (Double.isNaN(deficitKwh) || Double.isInfinite(deficitKwh) || deficitKwh <= 0.0) {
            throw new IllegalArgumentException("Deficit energy must be a finite positive number.");
        }
        return membersById.values().stream()
                .filter(candidate -> !candidate.getId().equals(targetMember.getId()))
                .filter(candidate -> estimateSupplyCapacity(candidate) > ENERGY_EPSILON)
                .max(Comparator.comparingDouble(candidate -> scoreDeficitCoverage(targetMember, candidate, deficitKwh)));
    }

    private double storeSurplusInMemberStorage(CommunityMember member, double surplusKwh) {
        double remaining = surplusKwh;
        for (Equipment equipment : member.getEquipments()) {
            if (remaining <= ENERGY_EPSILON) {
                break;
            }
            if (equipment instanceof StorageUnit storage) {
                remaining -= storage.store(remaining);
            }
        }
        return Math.max(0.0, remaining);
    }

    private double dischargeMemberStorageAndV2g(
            CommunityMember member,
            double deficitKwh,
            LocalDateTime stepTime) {
        double supplied = 0.0;
        for (Equipment equipment : member.getEquipments()) {
            double stillNeeded = deficitKwh - supplied;
            if (stillNeeded <= ENERGY_EPSILON) {
                break;
            }
            if (equipment instanceof StorageUnit storage) {
                supplied += storage.discharge(stillNeeded);
            }
        }
        for (Equipment equipment : member.getEquipments()) {
            double stillNeeded = deficitKwh - supplied;
            if (stillNeeded <= ENERGY_EPSILON) {
                break;
            }
            if (equipment instanceof LoadProductionUnit v2g) {
                double maxInject = Math.min(stillNeeded, v2g.getProductionCapacity());
                if (maxInject > ENERGY_EPSILON) {
                    supplied += v2g.discharge(maxInject);
                }
            }
        }
        return supplied;
    }

    private void submitAutomaticOffer(
            CommunityMember member,
            OfferType type,
            double quantityKwh,
            LocalDateTime stepTime) {
        double gridBuy = member.getContract().getGridBuyPrice(stepTime);
        double gridSell = member.getContract().getGridSellPrice(stepTime);
        double midpoint = (gridBuy + gridSell) / 2.0;
        double limitPrice = (type == OfferType.BUY) ? Math.max(midpoint, gridSell) : Math.min(midpoint, gridBuy);
        String offerId = "AUTO-" + offerSequence.getAndIncrement();
        Offer offer = new Offer(offerId, member, type, quantityKwh, limitPrice, stepTime);
        try {
            energyMarket.submitOffer(offer);
            member.proposeOffer(offer);
        } catch (ExpiredContractException | InvalidOfferException ex) {
            networkZone.triggerAlert("Offer rejected for member " + member.getId() + ": " + ex.getMessage());
        }
    }

    private List<Transaction> matchMarketOrders(LocalDateTime stepTime) {
        try {
            return energyMarket.matchOrders(stepTime, networkZone);
        } catch (GridCapacityException | InsufficientBalanceException ex) {
            networkZone.triggerAlert("Market clearing halted at " + stepTime + ": " + ex.getMessage());
            return List.of();
        }
    }

    private double scoreSurplusAbsorption(
            CommunityMember source,
            CommunityMember candidate,
            double surplusKwh) {
        double capacity = estimateAbsorptionCapacity(candidate);
        double grossTransfer = Math.min(surplusKwh, capacity);
        double distance = networkZone.getDistance(source, candidate);
        double loss = networkZone.calculateLineLoss(grossTransfer, distance);
        return grossTransfer - loss;
    }

    private double scoreDeficitCoverage(
            CommunityMember target,
            CommunityMember candidate,
            double deficitKwh) {
        double available = estimateSupplyCapacity(candidate);
        double grossTransfer = Math.min(deficitKwh, available);
        double distance = networkZone.getDistance(candidate, target);
        double loss = networkZone.calculateLineLoss(grossTransfer, distance);
        return grossTransfer - loss;
    }

    private double estimateAbsorptionCapacity(CommunityMember member) {
        double capacity = 0.0;
        for (Equipment equipment : member.getEquipments()) {
            if (!equipment.isActive()) {
                continue;
            }
            if (equipment instanceof HomeBattery battery) {
                capacity += Math.min(battery.getMaxPowerKw(), battery.getRemainingCapacityKwh());
            } else if (equipment instanceof Consumer consumer) {
                capacity += consumer.getEnergyNeed();
            }
        }
        return capacity;
    }

    private double estimateSupplyCapacity(CommunityMember member) {
        double supply = 0.0;
        for (Equipment equipment : member.getEquipments()) {
            if (!equipment.isActive()) {
                continue;
            }
            if (equipment instanceof Producer producer) {
                supply += producer.getProductionCapacity();
            }
            if (equipment instanceof StorageUnit storage) {
                supply += storage.getStorageLevel();
            }
        }
        return supply;
    }

    private void addMemberSavings(CommunityMember member, double amountEur) {
        if (amountEur > 0.0) {
            savingsByMemberId.merge(member.getId(), amountEur, Double::sum);
        }
    }

    private static void validateTimeStep(Duration timeStep) {
        if (timeStep == null || timeStep.isZero() || timeStep.isNegative()) {
            throw new IllegalArgumentException("Simulation time step must be strictly positive.");
        }
    }
}
