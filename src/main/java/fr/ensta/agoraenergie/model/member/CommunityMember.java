package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.interfaces.Negotiable;
import fr.ensta.agoraenergie.market.model.Offer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Abstract base class representing a participant in the local energy community.
 *
 * <p>Centralizes shared participant data and invariants: unique identifier, display name,
 * physical address and grid position, active energy {@link Contract}, owned {@link Equipment}
 * list, market negotiation capabilities via {@link Negotiable}, strictly encapsulated
 * financial balance with overdraft protection, and chronological production and consumption
 * histories.</p>
 */
public abstract class CommunityMember implements Negotiable {

    /** Unique identifier of this community member. */
    private final String id;

    /** Human-readable name of the household, condominium, or business. */
    private final String name;

    /** Physical street or grid connection address of this member. */
    private final String address;

    /** Physical position along the local network feeder in kilometers (non-negative). */
    private final double networkPositionKm;

    /** Maximum permitted negative balance (overdraft cushion) in euros (non-negative). */
    private final double overdraftLimit;

    /** Current financial account balance in euros. */
    private double balance;

    /** Active energy contract governing this member's billing rules. */
    private Contract contract;

    /** Owned energy equipment units connected to this member. */
    private final List<Equipment> equipments;

    /** Active market offers proposed by this member. */
    private final List<Offer> activeOffers;

    /** Historical energy production in kWh indexed by simulation timestamp. */
    private final Map<LocalDateTime, Double> productionHistory;

    /** Historical energy consumption in kWh indexed by simulation timestamp. */
    private final Map<LocalDateTime, Double> consumptionHistory;

    /**
     * Constructs a new {@code CommunityMember} with strict invariant validation.
     *
     * @param id                unique non-blank identifier of this member
     * @param name              non-blank display name of this member
     * @param address           non-blank physical address of this member
     * @param networkPositionKm physical position in the local grid in km ({@code >= 0})
     * @param initialBalance    starting financial balance in euros ({@code >= -overdraftLimit})
     * @param overdraftLimit    maximum allowed overdraft in euros ({@code >= 0})
     * @param contract          active energy contract associated with this member (non-null)
     * @throws IllegalArgumentException if any argument violates domain invariants
     */
    protected CommunityMember(
            String id,
            String name,
            String address,
            double networkPositionKm,
            double initialBalance,
            double overdraftLimit,
            Contract contract) {
        this.id = requireNonBlank(id, "Member ID");
        this.name = requireNonBlank(name, "Member name");
        this.address = requireNonBlank(address, "Member address");
        validateFiniteNonNegative(networkPositionKm, "Network position");
        validateFiniteNonNegative(overdraftLimit, "Overdraft limit");
        if (Double.isNaN(initialBalance) || Double.isInfinite(initialBalance)) {
            throw new IllegalArgumentException("Initial balance must be a finite number.");
        }
        if (initialBalance < -overdraftLimit) {
            throw new IllegalArgumentException(
                    "Initial balance (" + initialBalance + ") cannot be below minimum allowed balance (-"
                            + overdraftLimit + ").");
        }
        if (contract == null) {
            throw new IllegalArgumentException("Member contract must not be null.");
        }
        this.networkPositionKm = networkPositionKm;
        this.overdraftLimit = overdraftLimit;
        this.balance = initialBalance;
        this.contract = contract;
        this.equipments = new ArrayList<>();
        this.activeOffers = new ArrayList<>();
        this.productionHistory = new LinkedHashMap<>();
        this.consumptionHistory = new LinkedHashMap<>();
    }

    /**
     * Returns the unique identifier of this member.
     *
     * @return member identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the display name of this member.
     *
     * @return member name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the physical address of this member.
     *
     * @return physical address
     */
    public String getAddress() {
        return address;
    }

    /**
     * Returns the physical position of this member along the local network feeder in km.
     *
     * @return network position in km
     */
    public double getNetworkPositionKm() {
        return networkPositionKm;
    }

    /**
     * Returns the maximum permitted overdraft amount in euros.
     *
     * @return overdraft limit in EUR
     */
    public double getOverdraftLimit() {
        return overdraftLimit;
    }

    /**
     * Returns the minimum allowed financial balance ({@code -overdraftLimit}) in euros.
     *
     * @return minimum allowed balance in EUR
     */
    public double getMinAllowedBalance() {
        return -overdraftLimit;
    }

    /**
     * Returns the current financial balance in euros.
     *
     * @return account balance in EUR
     */
    public double getBalance() {
        return balance;
    }

    /**
     * Attaches an energy equipment unit to this member.
     *
     * @param equipment equipment to attach (non-null)
     * @throws IllegalArgumentException if {@code equipment} is null
     */
    public void addEquipment(Equipment equipment) {
        if (equipment == null) {
            throw new IllegalArgumentException("Equipment must not be null.");
        }
        equipments.add(equipment);
    }

    /**
     * Removes an energy equipment unit from this member.
     *
     * @param equipment equipment to remove
     * @return {@code true} if the equipment was present and removed
     */
    public boolean removeEquipment(Equipment equipment) {
        return equipment != null && equipments.remove(equipment);
    }

    /**
     * Returns an unmodifiable view of all equipment units owned by this member.
     *
     * @return unmodifiable list of equipment
     */
    public List<Equipment> getEquipments() {
        return List.copyOf(equipments);
    }

    /**
     * Credits a non-negative amount in euros to this member's account balance.
     *
     * @param amount amount to credit in EUR (finite and {@code >= 0})
     * @throws IllegalArgumentException if {@code amount} is negative or non-finite
     */
    public void credit(double amount) {
        validateFiniteNonNegative(amount, "Credit amount");
        this.balance += amount;
    }

    /**
     * Debits a non-negative amount in euros from this member's account balance,
     * refusing operations that would push the balance below {@link #getMinAllowedBalance()}.
     *
     * @param amount amount to debit in EUR (finite and {@code >= 0})
     * @throws IllegalArgumentException if {@code amount} is negative or non-finite
     * @throws IllegalStateException    if debiting {@code amount} would breach the overdraft limit
     */
    public void debit(double amount) {
        validateFiniteNonNegative(amount, "Debit amount");
        double projectedBalance = this.balance - amount;
        if (projectedBalance < getMinAllowedBalance() - 1e-9) {
            throw new IllegalStateException(
                    "Insufficient balance for member " + id + ": balance=" + balance
                            + ", debit=" + amount + ", minAllowed=" + getMinAllowedBalance() + ".");
        }
        this.balance = projectedBalance;
    }

    /**
     * Updates this member's balance by applying a signed delta (positive credits, negative debits)
     * while enforcing overdraft constraints.
     *
     * @param delta signed balance change in EUR (must be finite)
     * @throws IllegalArgumentException if {@code delta} is NaN or infinite
     * @throws IllegalStateException    if a negative delta would breach the overdraft limit
     */
    public void updateBalance(double delta) {
        if (Double.isNaN(delta) || Double.isInfinite(delta)) {
            throw new IllegalArgumentException("Balance delta must be a finite number.");
        }
        if (delta >= 0.0) {
            credit(delta);
        } else {
            debit(-delta);
        }
    }

    /**
     * Returns the active energy contract associated with this member.
     *
     * @return active contract
     */
    public Contract getContract() {
        return contract;
    }

    /**
     * Replaces the member's active energy contract after verifying profile-specific constraints.
     *
     * @param newContract replacement contract (non-null)
     * @throws IllegalArgumentException if {@code newContract} is null or violates member profile rules
     */
    public void setContract(Contract newContract) {
        if (newContract == null) {
            throw new IllegalArgumentException("Member contract must not be null.");
        }
        validateContract(newContract);
        this.contract = newContract;
    }

    /**
     * Hook allowing subclasses to enforce profile-specific contractual constraints.
     *
     * @param candidate contract to validate (guaranteed non-null)
     * @throws IllegalArgumentException if the contract does not satisfy profile rules
     */
    protected void validateContract(Contract candidate) {
        // Base member accepts any valid non-null Contract.
    }

    @Override
    public void proposeOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null.");
        }
        activeOffers.add(offer);
    }

    @Override
    public void acceptOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null.");
        }
        activeOffers.remove(offer);
    }

    @Override
    public void withdrawOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null.");
        }
        activeOffers.remove(offer);
    }

    /**
     * Returns an unmodifiable snapshot of currently active offers proposed by this member.
     *
     * @return unmodifiable list of active offers
     */
    public List<Offer> getActiveOffers() {
        return List.copyOf(activeOffers);
    }

    /**
     * Records energy produced by this member at a given timestamp, validating single-step limits.
     *
     * @param instant   simulation timestamp (non-null)
     * @param energyKwh produced energy in kWh (finite, {@code >= 0}, and {@code <= getMaxStepVolumeKwh()})
     * @throws IllegalArgumentException if any argument is invalid or exceeds single-step capacity
     */
    public void recordProduction(LocalDateTime instant, double energyKwh) {
        validateEnergyRecord(instant, energyKwh);
        Double existing = productionHistory.get(instant);
        double updated = (existing == null ? 0.0 : existing) + energyKwh;
        if (updated > getMaxStepVolumeKwh() + 1e-9) {
            throw new IllegalArgumentException(
                    "Recorded production (" + updated + " kWh) exceeds maximum step volume ("
                            + getMaxStepVolumeKwh() + " kWh) for member " + id + ".");
        }
        productionHistory.put(instant, updated);
    }

    /**
     * Records energy consumed by this member at a given timestamp, validating single-step limits.
     *
     * @param instant   simulation timestamp (non-null)
     * @param energyKwh consumed energy in kWh (finite, {@code >= 0}, and {@code <= getMaxStepVolumeKwh()})
     * @throws IllegalArgumentException if any argument is invalid or exceeds single-step capacity
     */
    public void recordConsumption(LocalDateTime instant, double energyKwh) {
        validateEnergyRecord(instant, energyKwh);
        Double existing = consumptionHistory.get(instant);
        double updated = (existing == null ? 0.0 : existing) + energyKwh;
        if (updated > getMaxStepVolumeKwh() + 1e-9) {
            throw new IllegalArgumentException(
                    "Recorded consumption (" + updated + " kWh) exceeds maximum step volume ("
                            + getMaxStepVolumeKwh() + " kWh) for member " + id + ".");
        }
        consumptionHistory.put(instant, updated);
    }

    /**
     * Bills an energy consumption volume using the member's active {@link Contract}, debits the
     * account balance, and records the consumption in history.
     *
     * @param energyKwh consumed energy in kWh
     * @param timestamp billing timestamp (non-null)
     * @return cost debited in EUR
     * @throws IllegalArgumentException if energy or timestamp is invalid or exceeds volume limits
     * @throws IllegalStateException    if the contract is inactive/expired or balance is insufficient
     */
    public double billConsumption(double energyKwh, LocalDateTime timestamp) {
        validateEnergyRecord(timestamp, energyKwh);
        Double existing = consumptionHistory.get(timestamp);
        double projectedVolume = (existing == null ? 0.0 : existing) + energyKwh;
        if (projectedVolume > getMaxStepVolumeKwh() + 1e-9) {
            throw new IllegalArgumentException(
                    "Consumption (" + projectedVolume + " kWh) exceeds maximum step volume ("
                            + getMaxStepVolumeKwh() + " kWh) for member " + id + ".");
        }
        double cost = contract.calculateEnergyCost(energyKwh, timestamp);
        debit(cost);
        consumptionHistory.put(timestamp, projectedVolume);
        return cost;
    }

    /**
     * Credits an energy injection volume using the member's active {@link Contract}, adds the
     * feed-in revenue to the account balance, and records the production in history.
     *
     * @param injectedKwh injected energy in kWh
     * @param timestamp   billing timestamp (non-null)
     * @return revenue credited in EUR
     * @throws IllegalArgumentException if energy or timestamp is invalid or exceeds volume limits
     * @throws IllegalStateException    if the contract is inactive/expired
     */
    public double creditProduction(double injectedKwh, LocalDateTime timestamp) {
        validateEnergyRecord(timestamp, injectedKwh);
        Double existing = productionHistory.get(timestamp);
        double projectedVolume = (existing == null ? 0.0 : existing) + injectedKwh;
        if (projectedVolume > getMaxStepVolumeKwh() + 1e-9) {
            throw new IllegalArgumentException(
                    "Production (" + projectedVolume + " kWh) exceeds maximum step volume ("
                            + getMaxStepVolumeKwh() + " kWh) for member " + id + ".");
        }
        double revenue = contract.calculateFeedInCredit(injectedKwh, timestamp);
        credit(revenue);
        productionHistory.put(timestamp, projectedVolume);
        return revenue;
    }

    /**
     * Returns an unmodifiable snapshot of this member's energy production history.
     *
     * @return unmodifiable map of timestamp to produced kWh
     */
    public Map<LocalDateTime, Double> getProductionHistory() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(productionHistory));
    }

    /**
     * Returns an unmodifiable snapshot of this member's energy consumption history.
     *
     * @return unmodifiable map of timestamp to consumed kWh
     */
    public Map<LocalDateTime, Double> getConsumptionHistory() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(consumptionHistory));
    }

    /**
     * Returns the cumulative energy produced across all recorded timestamps in kWh.
     *
     * @return total produced energy in kWh
     */
    public double getTotalProducedKwh() {
        double sum = 0.0;
        for (Double value : productionHistory.values()) {
            sum += value;
        }
        return sum;
    }

    /**
     * Returns the cumulative energy consumed across all recorded timestamps in kWh.
     *
     * @return total consumed energy in kWh
     */
    public double getTotalConsumedKwh() {
        double sum = 0.0;
        for (Double value : consumptionHistory.values()) {
            sum += value;
        }
        return sum;
    }

    /**
     * Returns the net cumulative energy balance ({@code totalProduced - totalConsumed}) in kWh.
     *
     * @return positive value for net producers, negative for net consumers
     */
    public double getNetEnergyBalanceKwh() {
        return getTotalProducedKwh() - getTotalConsumedKwh();
    }

    /**
     * Returns a short profile type identifier (e.g., {@code "RESIDENTIAL"} or {@code "PROFESSIONAL"}).
     *
     * @return member profile type
     */
    public abstract String getMemberType();

    /**
     * Returns the maximum energy volume in kWh this member profile may produce or consume
     * within a single simulation step.
     *
     * @return maximum single-step energy volume in kWh
     */
    public abstract double getMaxStepVolumeKwh();

    private void validateEnergyRecord(LocalDateTime instant, double energyKwh) {
        if (instant == null) {
            throw new IllegalArgumentException("Timestamp must not be null.");
        }
        validateFiniteNonNegative(energyKwh, "Energy volume");
    }

    /**
     * Validates that a string value is non-null and non-blank, returning its trimmed form.
     *
     * @param value     string to validate
     * @param fieldName descriptive field name
     * @return trimmed string
     */
    protected static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank.");
        }
        return value.trim();
    }

    /**
     * Validates that a double value is finite and non-negative.
     *
     * @param value     numeric value to validate
     * @param fieldName descriptive field name
     */
    protected static void validateFiniteNonNegative(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite non-negative number.");
        }
    }

    /**
     * Validates that a double value is finite and strictly positive.
     *
     * @param value     numeric value to validate
     * @param fieldName descriptive field name
     */
    protected static void validateFinitePositive(double value, String fieldName) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(fieldName + " must be a finite positive number.");
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof CommunityMember)) {
            return false;
        }
        CommunityMember other = (CommunityMember) obj;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return getClass().getSimpleName()
                + "{id='" + id + '\''
                + ", name='" + name + '\''
                + ", type='" + getMemberType() + '\''
                + ", balance=" + balance
                + ", contractId='" + contract.getContractId() + '\'' + '}';
    }
}
