package fr.ensta.agoraenergie.market.service;

import fr.ensta.agoraenergie.market.core.EnergyMarket;
import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.MarketStatisticsDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.ExpiredContractException;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.persistence.JsonMarketRepository;
import fr.ensta.agoraenergie.market.persistence.MarketRepository;
import fr.ensta.agoraenergie.market.ports.ContractValidator;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;
import fr.ensta.agoraenergie.market.pricing.PricingStrategy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Façade publique du module Energy Market : point d'entrée unique pour les autres modules,
 * la CLI et la future interface JavaFX.
 * <p>
 * La façade ne contient aucun algorithme : elle délègue à {@link EnergyMarket} et convertit les
 * objets du modèle en DTO immuables ({@link OfferDTO}, {@link TransactionDTO},
 * {@link MarketStatisticsDTO}, {@link MarketHistoryDTO}). Elle est thread-safe et peut être appelée
 * depuis un {@code javafx.concurrent.Task} (les opérations d'écriture sur disque ne doivent pas
 * être lancées sur le JavaFX Application Thread).
 *
 * <pre>{@code
 * MarketService market = MarketService.builder()
 *         .dataDirectory(Paths.get("data", "market"))
 *         .energyProvider(energyAdapter)
 *         .gridProvider(gridAdapter)
 *         .contractValidator(contractAdapter)
 *         .build();
 * market.start();
 * market.registerParticipant(aliceAdapter);
 * OfferDTO offer = market.createSellOffer("alice", new BigDecimal("5"), new BigDecimal("0.18"));
 * List<TransactionDTO> trades = market.runMatching();
 * }</pre>
 */
public final class MarketService {

    /** Propriété système permettant de changer le répertoire de données par défaut. */
    public static final String DATA_DIR_PROPERTY = "agora.market.dataDir";

    private final EnergyMarket market;

    /**
     * @param market marché à exposer
     */
    public MarketService(EnergyMarket market) {
        this.market = Objects.requireNonNull(market, "market");
    }

    /** @return un constructeur de service */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return le répertoire par défaut : propriété {@value #DATA_DIR_PROPERTY} ou {@code data/market}
     * (relatif au répertoire de travail, c'est-à-dire la racine du projet sous Maven/IntelliJ)
     */
    public static Path defaultDataDirectory() {
        String configured = System.getProperty(DATA_DIR_PROPERTY);
        return configured == null || configured.trim().isEmpty() ? Paths.get("data", "market") : Paths.get(configured);
    }

    // ============================================================ cycle de vie

    /** Démarre le marché (chargement de la configuration et reconstruction depuis le journal). */
    public void start() {
        market.start();
    }

    /** Arrête le marché (les consultations restent possibles). */
    public void stop() {
        market.stop();
    }

    /** @return {@code true} si le marché est démarré */
    public boolean isRunning() {
        return market.isRunning();
    }

    /**
     * @param participant participant à enregistrer (adaptateur du module Membres)
     */
    public void registerParticipant(MarketParticipant participant) {
        market.registerParticipant(participant);
    }

    /**
     * @param participantId participant à retirer
     * @return {@code true} s'il était enregistré
     */
    public boolean unregisterParticipant(String participantId) {
        return market.unregisterParticipant(participantId);
    }

    // ================================================================== offres

    /**
     * Crée une offre avec la validité par défaut.
     *
     * @param participantId participant
     * @param type          BUY ou SELL
     * @param quantity      quantité (kWh)
     * @param limitPrice    prix limite (EUR/kWh)
     * @return l'offre créée
     * @throws InvalidOfferException        paramètres invalides / participant inconnu
     * @throws ExpiredContractException     contrat invalide
     * @throws InsufficientBalanceException solde insuffisant (achat)
     * @throws InsufficientEnergyException  énergie insuffisante (vente)
     */
    public OfferDTO createOffer(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice)
            throws InvalidOfferException, ExpiredContractException, InsufficientBalanceException,
            InsufficientEnergyException {
        return OfferDTO.from(market.submitOffer(participantId, type, quantity, limitPrice));
    }

    /**
     * Crée une offre avec une durée de validité explicite.
     *
     * @param participantId participant
     * @param type          BUY ou SELL
     * @param quantity      quantité (kWh)
     * @param limitPrice    prix limite (EUR/kWh)
     * @param validity      durée de validité
     * @return l'offre créée
     * @throws InvalidOfferException        paramètres invalides / participant inconnu
     * @throws ExpiredContractException     contrat invalide
     * @throws InsufficientBalanceException solde insuffisant (achat)
     * @throws InsufficientEnergyException  énergie insuffisante (vente)
     */
    public OfferDTO createOffer(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice,
                                Duration validity) throws InvalidOfferException, ExpiredContractException,
            InsufficientBalanceException, InsufficientEnergyException {
        return OfferDTO.from(market.submitOffer(participantId, type, quantity, limitPrice, validity));
    }

    /**
     * Crée une offre d'achat avec la validité par défaut.
     *
     * @param participantId acheteur
     * @param quantity      quantité (kWh)
     * @param maxPrice      prix maximum (EUR/kWh)
     * @return l'offre créée
     * @throws InvalidOfferException        paramètres invalides / participant inconnu
     * @throws ExpiredContractException     contrat invalide
     * @throws InsufficientBalanceException solde insuffisant
     * @throws InsufficientEnergyException  jamais levée pour un achat (signature commune)
     */
    public OfferDTO createBuyOffer(String participantId, BigDecimal quantity, BigDecimal maxPrice)
            throws InvalidOfferException, ExpiredContractException, InsufficientBalanceException,
            InsufficientEnergyException {
        return createOffer(participantId, OfferType.BUY, quantity, maxPrice);
    }

    /**
     * Crée une offre de vente avec la validité par défaut.
     *
     * @param participantId vendeur
     * @param quantity      quantité (kWh)
     * @param minPrice      prix minimum (EUR/kWh)
     * @return l'offre créée
     * @throws InvalidOfferException        paramètres invalides / participant inconnu
     * @throws ExpiredContractException     contrat invalide
     * @throws InsufficientBalanceException jamais levée pour une vente (signature commune)
     * @throws InsufficientEnergyException  énergie insuffisante
     */
    public OfferDTO createSellOffer(String participantId, BigDecimal quantity, BigDecimal minPrice)
            throws InvalidOfferException, ExpiredContractException, InsufficientBalanceException,
            InsufficientEnergyException {
        return createOffer(participantId, OfferType.SELL, quantity, minPrice);
    }

    /**
     * @param offerId offre à annuler
     * @return l'offre annulée
     * @throws InvalidOfferException si l'offre est introuvable ou déjà clôturée
     */
    public OfferDTO cancelOffer(String offerId) throws InvalidOfferException {
        return OfferDTO.from(market.cancelOffer(offerId));
    }

    /**
     * @param offerId identifiant
     * @return l'offre (active ou historique)
     */
    public Optional<OfferDTO> getOffer(String offerId) {
        Optional<Offer> offer = market.getOffer(offerId);
        return offer.isPresent() ? Optional.of(OfferDTO.from(offer.get())) : Optional.<OfferDTO>empty();
    }

    /** @return les offres ouvertes */
    public List<OfferDTO> getActiveOffers() {
        return toOfferDtos(market.getActiveOffers());
    }

    /** @return les offres d'achat ouvertes, par priorité */
    public List<OfferDTO> getBuyOffers() {
        return toOfferDtos(market.getActiveBuyOffers());
    }

    /** @return les offres de vente ouvertes, par priorité */
    public List<OfferDTO> getSellOffers() {
        return toOfferDtos(market.getActiveSellOffers());
    }

    /**
     * @param participantId participant
     * @return toutes ses offres (historique compris)
     */
    public List<OfferDTO> getOffersByParticipant(String participantId) {
        return toOfferDtos(market.getOffersByParticipant(participantId));
    }

    /** @return toutes les offres, y compris annulées, expirées et exécutées */
    public List<OfferDTO> getAllOffers() {
        return toOfferDtos(market.getAllOffers());
    }

    /** @return les offres clôturées (historique) */
    public List<OfferDTO> getClosedOffers() {
        return toOfferDtos(market.getClosedOffers());
    }

    /** @return les offres expirées lors de cet appel */
    public List<OfferDTO> expireOffers() {
        return toOfferDtos(market.expireOffers());
    }

    // ============================================================ transactions

    /** @return les transactions produites par ce cycle d'appariement */
    public List<TransactionDTO> runMatching() {
        return toTransactionDtos(market.runMatching());
    }

    /** @return toutes les transactions */
    public List<TransactionDTO> getTransactions() {
        return toTransactionDtos(market.getTransactions());
    }

    /**
     * @param transactionId identifiant
     * @return la transaction
     */
    public Optional<TransactionDTO> getTransaction(String transactionId) {
        Optional<Transaction> tx = market.getTransaction(transactionId);
        return tx.isPresent() ? Optional.of(TransactionDTO.from(tx.get())) : Optional.<TransactionDTO>empty();
    }

    /**
     * @param participantId participant
     * @return ses transactions (acheteur ou vendeur)
     */
    public List<TransactionDTO> getTransactionsByParticipant(String participantId) {
        return toTransactionDtos(market.getTransactionsByParticipant(participantId));
    }

    /**
     * @param from début inclus
     * @param to   fin exclue
     * @return les transactions créées dans l'intervalle
     */
    public List<TransactionDTO> getTransactionsBetween(Instant from, Instant to) {
        return toTransactionDtos(market.getTransactionsBetween(from, to));
    }

    // ================================================================== marché

    /**
     * @param strategy nouvelle stratégie tarifaire (une stratégie personnalisée doit être déclarée avec
     *                 {@link fr.ensta.agoraenergie.market.pricing.PricingStrategies#register})
     */
    public void setPricingStrategy(PricingStrategy strategy) {
        market.setPricingStrategy(strategy);
    }

    /** @return le nom de la stratégie active ({@code FIXED}, {@code AUCTION}, {@code DYNAMIC}...) */
    public String getPricingStrategyName() {
        return market.getPricingStrategy().getName();
    }

    /** @return la description de la stratégie active (nom et paramètres) */
    public String getPricingStrategyDescription() {
        return market.getPricingStrategy().describe();
    }

    /** @return la configuration active */
    public MarketConfiguration getConfiguration() {
        return market.getConfiguration();
    }

    /**
     * @param configuration nouvelle configuration
     */
    public void updateConfiguration(MarketConfiguration configuration) {
        market.updateConfiguration(configuration);
    }

    /** @return les statistiques du marché */
    public MarketStatisticsDTO getStatistics() {
        return market.getStatistics();
    }

    // =============================================================== historique

    /** @return l'historique complet */
    public List<MarketHistoryDTO> getFullHistory() {
        return toHistoryDtos(market.getHistoryService().getFullHistory());
    }

    /**
     * @param types types recherchés
     * @return les événements de ces types
     */
    public List<MarketHistoryDTO> getHistoryByType(MarketEventType... types) {
        return toHistoryDtos(market.getHistoryService().getEventsByType(types));
    }

    /**
     * @param offerId offre
     * @return l'historique de l'offre
     */
    public List<MarketHistoryDTO> getOfferHistory(String offerId) {
        return toHistoryDtos(market.getHistoryService().getOfferHistory(offerId));
    }

    /**
     * @param transactionId transaction
     * @return l'historique de la transaction
     */
    public List<MarketHistoryDTO> getTransactionHistory(String transactionId) {
        return toHistoryDtos(market.getHistoryService().getTransactionHistory(transactionId));
    }

    /**
     * @param participantId participant
     * @return les événements le concernant
     */
    public List<MarketHistoryDTO> getParticipantHistory(String participantId) {
        return toHistoryDtos(market.getHistoryService().getParticipantHistory(participantId));
    }

    /**
     * @param from début inclus
     * @param to   fin exclue
     * @return les événements de l'intervalle
     */
    public List<MarketHistoryDTO> getHistoryBetween(Instant from, Instant to) {
        return toHistoryDtos(market.getHistoryService().getEventsBetween(from, to));
    }

    // ============================================================= observateurs

    /**
     * @param listener observateur (ex. contrôleur JavaFX)
     */
    public void addListener(MarketEventListener listener) {
        market.addListener(listener);
    }

    /**
     * @param listener observateur à retirer
     * @return {@code true} s'il était enregistré
     */
    public boolean removeListener(MarketEventListener listener) {
        return market.removeListener(listener);
    }

    /** @return le marché sous-jacent (intégration avancée entre modules métier) */
    public EnergyMarket getEnergyMarket() {
        return market;
    }

    // ================================================================== outils

    private static List<OfferDTO> toOfferDtos(List<Offer> offers) {
        List<OfferDTO> result = new ArrayList<>(offers.size());
        for (Offer offer : offers) {
            result.add(OfferDTO.from(offer));
        }
        return Collections.unmodifiableList(result);
    }

    private static List<TransactionDTO> toTransactionDtos(List<Transaction> transactions) {
        List<TransactionDTO> result = new ArrayList<>(transactions.size());
        for (Transaction tx : transactions) {
            result.add(TransactionDTO.from(tx));
        }
        return Collections.unmodifiableList(result);
    }

    private static List<MarketHistoryDTO> toHistoryDtos(List<MarketEvent> events) {
        List<MarketHistoryDTO> result = new ArrayList<>(events.size());
        for (MarketEvent event : events) {
            result.add(MarketHistoryDTO.from(event));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Constructeur de {@link MarketService}. Les trois ports (énergie, réseau, contrats) sont
     * obligatoires : il n'existe volontairement pas d'implémentation permissive implicite.
     */
    public static final class Builder {
        private Path dataDirectory;
        private MarketRepository repository;
        private EnergyAvailabilityProvider energyProvider;
        private GridCapacityProvider gridProvider;
        private ContractValidator contractValidator;
        private Clock clock = Clock.systemUTC();

        private Builder() {
        }

        /**
         * @param directory répertoire de stockage (défaut : {@link #defaultDataDirectory()})
         * @return ce constructeur
         */
        public Builder dataDirectory(Path directory) {
            this.dataDirectory = directory;
            return this;
        }

        /**
         * @param value dépôt personnalisé (prioritaire sur {@link #dataDirectory(Path)})
         * @return ce constructeur
         */
        public Builder repository(MarketRepository value) {
            this.repository = value;
            return this;
        }

        /**
         * @param value port Équipements
         * @return ce constructeur
         */
        public Builder energyProvider(EnergyAvailabilityProvider value) {
            this.energyProvider = value;
            return this;
        }

        /**
         * @param value port Réseau
         * @return ce constructeur
         */
        public Builder gridProvider(GridCapacityProvider value) {
            this.gridProvider = value;
            return this;
        }

        /**
         * @param value port Contrats
         * @return ce constructeur
         */
        public Builder contractValidator(ContractValidator value) {
            this.contractValidator = value;
            return this;
        }

        /**
         * @param value horloge (défaut : UTC système)
         * @return ce constructeur
         */
        public Builder clock(Clock value) {
            this.clock = value;
            return this;
        }

        /**
         * @return le service (non démarré : appeler {@link MarketService#start()})
         * @throws NullPointerException si un port obligatoire est absent
         */
        public MarketService build() {
            Objects.requireNonNull(energyProvider, "energyProvider obligatoire");
            Objects.requireNonNull(gridProvider, "gridProvider obligatoire");
            Objects.requireNonNull(contractValidator, "contractValidator obligatoire");
            MarketRepository repo = repository != null ? repository
                    : new JsonMarketRepository(dataDirectory != null ? dataDirectory : defaultDataDirectory());
            return new MarketService(new EnergyMarket(repo, energyProvider, gridProvider, contractValidator, clock));
        }
    }
}
