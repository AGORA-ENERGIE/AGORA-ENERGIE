package fr.ensta.agoraenergie.model.member;

import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.equipment.Equipment;
import fr.ensta.agoraenergie.model.interfaces.Negotiable;
import fr.ensta.agoraenergie.model.market.Offer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Local stub representing an abstract participant of the local energy community.
 */
public abstract class CommunityMember implements Negotiable {

    /**
     * Unique member identifier.
     */
    private final String id;

    /**
     * Current financial balance in EUR.
     */
    private double balance;

    /**
     * Active energy supply contract associated with this member.
     */
    private Contract contract;

    /**
     * Owned energy equipment units.
     */
    private final List<Equipment> equipments;

    /**
     * Historical energy production indexed by simulation instant.
     */
    private final Map<LocalDateTime, Double> productionHistory;

    /**
     * Historical energy consumption indexed by simulation instant.
     */
    private final Map<LocalDateTime, Double> consumptionHistory;

    /**
     * Active offers proposed by this member.
     */
    private final List<Offer> activeOffers;

    /**
     * Creates a community member with an initial balance and contract.
     *
     * @param id             unique member identifier
     * @param initialBalance starting balance in EUR
     * @param contract       active energy contract
     * @throws IllegalArgumentException if id is null/blank or contract is null
     */
    protected CommunityMember(String id, double initialBalance, Contract contract) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Member id must not be null or blank");
        }
        if (contract == null) {
            throw new IllegalArgumentException("Member contract must not be null");
        }
        this.id = id;
        this.balance = initialBalance;
        this.contract = contract;
        this.equipments = new ArrayList<>();
        this.productionHistory = new LinkedHashMap<>();
        this.consumptionHistory = new LinkedHashMap<>();
        this.activeOffers = new ArrayList<>();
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
     * Attaches an equipment unit to this member.
     *
     * @param equipment equipment to add
     * @throws IllegalArgumentException if equipment is null
     */
    public void addEquipment(Equipment equipment) {
        if (equipment == null) {
            throw new IllegalArgumentException("Equipment must not be null");
        }
        equipments.add(equipment);
    }

    /**
     * Returns an immutable view of the equipment owned by this member.
     *
     * @return unmodifiable list of equipment
     */
    public List<Equipment> getEquipments() {
        return List.copyOf(equipments);
    }

    /**
     * Returns the current financial balance in EUR.
     *
     * @return financial balance in EUR
     */
    public double getBalance() {
        return balance;
    }

    /**
     * Updates the member's financial balance by applying a signed delta.
     *
     * @param delta positive credit or negative debit in EUR
     */
    public void updateBalance(double delta) {
        this.balance += delta;
    }

    /**
     * Records energy produced by this member at a given instant.
     *
     * @param instant   simulation timestamp
     * @param energyKwh produced energy in kWh
     */
    public void recordProduction(LocalDateTime instant, double energyKwh) {
        if (instant == null || energyKwh < 0.0) {
            throw new IllegalArgumentException("Valid instant and non-negative energy are required");
        }
        productionHistory.merge(instant, energyKwh, Double::sum);
    }

    /**
     * Records energy consumed by this member at a given instant.
     *
     * @param instant   simulation timestamp
     * @param energyKwh consumed energy in kWh
     */
    public void recordConsumption(LocalDateTime instant, double energyKwh) {
        if (instant == null || energyKwh < 0.0) {
            throw new IllegalArgumentException("Valid instant and non-negative energy are required");
        }
        consumptionHistory.merge(instant, energyKwh, Double::sum);
    }

    /**
     * Returns an immutable snapshot of the production history.
     *
     * @return unmodifiable production history map
     */
    public Map<LocalDateTime, Double> getProductionHistory() {
        return Map.copyOf(productionHistory);
    }

    /**
     * Returns an immutable snapshot of the consumption history.
     *
     * @return unmodifiable consumption history map
     */
    public Map<LocalDateTime, Double> getConsumptionHistory() {
        return Map.copyOf(consumptionHistory);
    }

    /**
     * Returns the active contract of this member.
     *
     * @return active contract
     */
    public Contract getContract() {
        return contract;
    }

    /**
     * Replaces the active contract of this member.
     *
     * @param contract new contract
     * @throws IllegalArgumentException if contract is null
     */
    public void setContract(Contract contract) {
        if (contract == null) {
            throw new IllegalArgumentException("Contract must not be null");
        }
        this.contract = contract;
    }

    @Override
    public void proposeOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null");
        }
        activeOffers.add(offer);
    }

    @Override
    public void acceptOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null");
        }
        activeOffers.remove(offer);
    }

    @Override
    public void withdrawOffer(Offer offer) {
        if (offer == null) {
            throw new IllegalArgumentException("Offer must not be null");
        }
        activeOffers.remove(offer);
    }
}
