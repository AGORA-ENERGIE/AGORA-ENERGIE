package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.exception.ExpiredContractException;
import fr.ensta.agoraenergie.market.exception.GridCapacityException;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.ports.ContractValidator;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;
import fr.ensta.agoraenergie.market.pricing.PricingStrategy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Centralise toutes les validations métier du marché. Chaque méthode lève l'exception métier
 * précise correspondant à la règle violée, sans jamais la masquer.
 */
public final class MarketValidator {

    private final ContractValidator contractValidator;
    private final EnergyAvailabilityProvider energyProvider;
    private final GridCapacityProvider gridProvider;

    /**
     * @param contractValidator port Contrats
     * @param energyProvider    port Équipements (énergie disponible)
     * @param gridProvider      port Réseau
     */
    public MarketValidator(ContractValidator contractValidator, EnergyAvailabilityProvider energyProvider,
                           GridCapacityProvider gridProvider) {
        this.contractValidator = Objects.requireNonNull(contractValidator, "contractValidator");
        this.energyProvider = Objects.requireNonNull(energyProvider, "energyProvider");
        this.gridProvider = Objects.requireNonNull(gridProvider, "gridProvider");
    }

    /**
     * Valide les paramètres d'une nouvelle offre.
     *
     * @param participantId participant
     * @param type          type
     * @param quantity      quantité (kWh) : &gt; 0, 3 décimales max
     * @param limitPrice    prix (EUR/kWh) : &gt; 0, 4 décimales max, &le; prix maximal configuré
     * @param createdAt     date de création
     * @param expiresAt     date d'expiration : postérieure à la création
     * @param configuration configuration du marché
     * @throws InvalidOfferException si une règle est violée
     */
    public void validateOfferParameters(String participantId, OfferType type, BigDecimal quantity,
                                        BigDecimal limitPrice, Instant createdAt, Instant expiresAt,
                                        MarketConfiguration configuration) throws InvalidOfferException {
        if (participantId == null || participantId.trim().isEmpty()) {
            throw new InvalidOfferException("L'identifiant du participant est obligatoire");
        }
        if (type == null) {
            throw new InvalidOfferException("Le type d'offre (BUY/SELL) est obligatoire");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new InvalidOfferException("La quantité doit être strictement positive");
        }
        if (quantity.stripTrailingZeros().scale() > Offer.QUANTITY_SCALE) {
            throw new InvalidOfferException("La quantité ne peut pas avoir plus de " + Offer.QUANTITY_SCALE
                    + " décimales (précision 1 Wh)");
        }
        if (limitPrice == null || limitPrice.signum() <= 0) {
            throw new InvalidOfferException("Le prix limite doit être strictement positif");
        }
        if (limitPrice.stripTrailingZeros().scale() > Offer.PRICE_SCALE) {
            throw new InvalidOfferException("Le prix ne peut pas avoir plus de " + Offer.PRICE_SCALE + " décimales");
        }
        if (limitPrice.compareTo(configuration.getMaxOfferPrice()) > 0) {
            throw new InvalidOfferException("Prix limite " + limitPrice.toPlainString()
                    + " supérieur au maximum autorisé " + configuration.getMaxOfferPrice().toPlainString() + " EUR/kWh");
        }
        if (expiresAt == null || createdAt == null) {
            throw new InvalidOfferException("Les dates de création et d'expiration sont obligatoires");
        }
        if (!expiresAt.isAfter(createdAt)) {
            throw new InvalidOfferException("La date d'expiration (" + expiresAt
                    + ") doit être postérieure à la date de création (" + createdAt + ")");
        }
    }

    /**
     * @param participantId participant
     * @param at            instant
     * @throws ExpiredContractException si le participant n'a pas de contrat valide
     */
    public void validateContract(String participantId, Instant at) throws ExpiredContractException {
        if (!contractValidator.hasValidContract(participantId, at)) {
            throw new ExpiredContractException(participantId,
                    "Contrat invalide ou expiré pour le participant '" + participantId + "'");
        }
    }

    /**
     * @param buyerId  acheteur
     * @param sellerId vendeur
     * @param quantity quantité
     * @param at       instant
     * @throws ExpiredContractException si une condition contractuelle n'est pas remplie
     */
    public void validateTradeContracts(String buyerId, String sellerId, BigDecimal quantity, Instant at)
            throws ExpiredContractException {
        contractValidator.validateTradeConditions(buyerId, sellerId, quantity, at);
    }

    /**
     * @param sellerId vendeur
     * @param quantity quantité requise (kWh)
     * @throws InsufficientEnergyException si l'énergie disponible est insuffisante
     */
    public void validateEnergyAvailability(String sellerId, BigDecimal quantity) throws InsufficientEnergyException {
        BigDecimal available = energyProvider.getAvailableEnergy(sellerId);
        if (available == null || available.compareTo(quantity) < 0) {
            throw new InsufficientEnergyException(sellerId, quantity, available);
        }
    }

    /**
     * @param buyer  acheteur
     * @param amount montant requis (EUR)
     * @throws InsufficientBalanceException si le solde est insuffisant
     */
    public void validateFunds(MarketParticipant buyer, BigDecimal amount) throws InsufficientBalanceException {
        if (!buyer.canAfford(amount)) {
            throw new InsufficientBalanceException(buyer.getParticipantId(), amount, buyer.getBalance());
        }
    }

    /**
     * Vérifie la compatibilité de deux offres.
     *
     * @param buy  offre d'achat
     * @param sell offre de vente
     * @param at   instant
     * @throws InvalidOfferException si les offres ne sont pas compatibles (motif précis)
     */
    public void validateCompatibility(Offer buy, Offer sell, Instant at) throws InvalidOfferException {
        if (!buy.isBuy() || !sell.isSell()) {
            throw new InvalidOfferException("Une transaction associe une offre d'achat et une offre de vente");
        }
        if (!buy.isTradableAt(at)) {
            throw new InvalidOfferException("Offre d'achat non négociable (" + buy.getStatus() + ")", buy.getId());
        }
        if (!sell.isTradableAt(at)) {
            throw new InvalidOfferException("Offre de vente non négociable (" + sell.getStatus() + ")", sell.getId());
        }
        if (buy.getParticipantId().equals(sell.getParticipantId())) {
            throw new InvalidOfferException("Un participant ne peut pas acheter sa propre offre de vente", buy.getId());
        }
        if (buy.getLimitPrice().compareTo(sell.getLimitPrice()) < 0) {
            throw new InvalidOfferException("Prix incompatibles : achat max " + buy.getLimitPrice().toPlainString()
                    + " < vente min " + sell.getLimitPrice().toPlainString(), buy.getId());
        }
    }

    /**
     * Vérification finale avant exécution : compatibilité, quantité et prix.
     *
     * @param buy      offre d'achat
     * @param sell     offre de vente
     * @param quantity quantité de la transaction
     * @param price    prix de la transaction
     * @param at       instant
     * @throws InvalidOfferException si la transaction n'est plus exécutable
     */
    public void validateExecution(Offer buy, Offer sell, BigDecimal quantity, BigDecimal price, Instant at)
            throws InvalidOfferException {
        validateCompatibility(buy, sell, at);
        if (quantity.signum() <= 0 || quantity.compareTo(buy.getRemainingQuantity()) > 0
                || quantity.compareTo(sell.getRemainingQuantity()) > 0) {
            throw new InvalidOfferException("Quantité " + quantity.toPlainString()
                    + " supérieure aux quantités restantes des offres");
        }
        if (!PricingStrategy.isWithinLimits(price, buy, sell)) {
            throw new InvalidOfferException("Prix " + price.toPlainString() + " hors des limites des offres");
        }
    }

    /**
     * Validation réseau d'un transfert.
     *
     * @param sellerId vendeur
     * @param buyerId  acheteur
     * @param quantity quantité (kWh)
     * @throws GridCapacityException si le transfert est impossible ou dépasse la capacité
     */
    public void validateGridTransfer(String sellerId, String buyerId, BigDecimal quantity)
            throws GridCapacityException {
        BigDecimal capacity = gridProvider.getAvailableTransitCapacity(sellerId, buyerId);
        if (!gridProvider.canTransfer(sellerId, buyerId, quantity)) {
            throw new GridCapacityException(sellerId, buyerId, quantity, capacity,
                    "Transfert refusé par le réseau entre '" + sellerId + "' et '" + buyerId + "'");
        }
        if (capacity == null || capacity.compareTo(quantity) < 0) {
            throw new GridCapacityException(sellerId, buyerId, quantity, capacity,
                    "Capacité réseau insuffisante : " + quantity.toPlainString() + " kWh demandés, "
                            + (capacity == null ? "?" : capacity.toPlainString()) + " kWh disponibles");
        }
    }
}
