package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.dto.MarketStatisticsDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.exception.ExpiredContractException;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.InsufficientEnergyException;
import fr.ensta.agoraenergie.market.exception.InvalidOfferException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketContext;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.MarketEvents;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.OfferType;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;
import fr.ensta.agoraenergie.market.persistence.JournalReadResult;
import fr.ensta.agoraenergie.market.persistence.MarketHistoryService;
import fr.ensta.agoraenergie.market.persistence.MarketRepository;
import fr.ensta.agoraenergie.market.persistence.MarketState;
import fr.ensta.agoraenergie.market.persistence.MarketStateReconstructor;
import fr.ensta.agoraenergie.market.ports.ContractValidator;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;
import fr.ensta.agoraenergie.market.pricing.PricingStrategies;
import fr.ensta.agoraenergie.market.pricing.PricingStrategy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

/**
 * Classe centrale du marché P2P de l'énergie : elle <em>coordonne</em> les composants
 * spécialisés sans porter elle-même les algorithmes.
 * <ul>
 *     <li>{@link OrderBook} : stockage et priorités des offres ouvertes ;</li>
 *     <li>{@link MatchingEngine} : recherche des appariements ;</li>
 *     <li>{@link PricingStrategy} : calcul du prix (interchangeable) ;</li>
 *     <li>{@link MarketValidator} : règles métier ;</li>
 *     <li>{@link TransactionExecutor} : exécution sécurisée des transactions ;</li>
 *     <li>{@link MarketRepository} / {@link MarketHistoryService} : persistance et historique.</li>
 * </ul>
 *
 * <h2>Cycle de vie</h2>
 * {@link #start()} crée les fichiers si besoin, charge la configuration, rejoue le journal pour
 * reconstruire les offres et transactions, puis expire les offres périmées. {@link #stop()}
 * journalise l'arrêt ; les opérations de modification sont alors refusées
 * ({@link IllegalStateException}) tandis que les consultations restent possibles.
 *
 * <h2>Concurrence</h2>
 * Toutes les opérations publiques sont protégées par un verrou équitable unique : création,
 * annulation, expiration et appariement ne peuvent pas s'entrelacer. Les méthodes sont donc
 * utilisables depuis n'importe quel thread (ex. {@code javafx.concurrent.Task}). Les objets
 * retournés sont des copies : les modifier n'a aucun effet sur le marché.
 *
 * <h2>Journalisation</h2>
 * Pour la création, l'annulation et l'expiration, l'événement est écrit dans le journal
 * <em>avant</em> la modification de l'état en mémoire : si l'écriture échoue, l'état est inchangé.
 */
public final class EnergyMarket {

    private final ReentrantLock lock = new ReentrantLock(true);
    private final MarketRepository repository;
    private final EnergyAvailabilityProvider energyProvider;
    private final Clock clock;
    private final ParticipantRegistry participants = new ParticipantRegistry();
    private final OrderBook orderBook = new OrderBook();
    private final MatchingEngine matchingEngine = new MatchingEngine();
    private final MarketValidator validator;
    private final MarketEventPublisher publisher;
    private final TransactionExecutor executor;
    private final MarketHistoryService historyService;
    private final Map<String, Offer> offers = new LinkedHashMap<>();
    private final Map<String, Transaction> transactions = new LinkedHashMap<>();

    private volatile MarketConfiguration configuration = MarketConfiguration.defaults();
    private volatile PricingStrategy pricingStrategy = PricingStrategies.defaultStrategy();
    private volatile boolean running;
    private long nextOfferSequence = 1;
    private BigDecimal lastTradePrice;

    /**
     * Crée un marché utilisant l'horloge système (UTC).
     *
     * @param repository        persistance
     * @param energyProvider    port Équipements
     * @param gridProvider      port Réseau
     * @param contractValidator port Contrats
     */
    public EnergyMarket(MarketRepository repository, EnergyAvailabilityProvider energyProvider,
                        GridCapacityProvider gridProvider, ContractValidator contractValidator) {
        this(repository, energyProvider, gridProvider, contractValidator, Clock.systemUTC());
    }

    /**
     * @param repository        persistance
     * @param energyProvider    port Équipements
     * @param gridProvider      port Réseau
     * @param contractValidator port Contrats
     * @param clock             horloge (injectable pour les tests et la simulation)
     */
    public EnergyMarket(MarketRepository repository, EnergyAvailabilityProvider energyProvider,
                        GridCapacityProvider gridProvider, ContractValidator contractValidator, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.energyProvider = Objects.requireNonNull(energyProvider, "energyProvider");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.validator = new MarketValidator(contractValidator, energyProvider, gridProvider);
        this.publisher = new MarketEventPublisher(repository);
        this.executor = new TransactionExecutor(validator, participants, energyProvider, gridProvider, publisher, clock);
        this.historyService = new MarketHistoryService(repository);
    }

    // ================================================================ cycle de vie

    /**
     * Démarre le marché : initialise le stockage, charge la configuration, reconstruit l'état
     * depuis le journal et expire les offres périmées. Sans effet si le marché est déjà démarré.
     *
     * @throws fr.ensta.agoraenergie.market.exception.MarketPersistenceException si le stockage est inaccessible
     * @throws IllegalArgumentException si la configuration enregistrée désigne une stratégie invalide
     */
    public void start() {
        lock.lock();
        try {
            if (running) {
                return;
            }
            repository.initialize();
            Optional<MarketConfiguration> stored = repository.loadConfiguration();
            MarketConfiguration cfg = stored.isPresent() ? stored.get() : MarketConfiguration.defaults();
            if (!stored.isPresent()) {
                repository.saveConfiguration(cfg);
            }
            PricingStrategy strategy = PricingStrategies.create(cfg.getPricingStrategyName(), cfg.getPricingParameters());

            JournalReadResult journal = repository.readJournal();
            MarketState state = new MarketStateReconstructor().rebuild(journal.getEvents());
            offers.clear();
            transactions.clear();
            orderBook.clear();
            offers.putAll(state.getOffers());
            transactions.putAll(state.getTransactions());
            for (Offer offer : offers.values()) {
                if (offer.isOpen()) {
                    orderBook.add(offer);
                }
            }
            nextOfferSequence = state.getMaxOfferSequence() + 1;
            lastTradePrice = state.getLastTradePrice();
            configuration = cfg;
            pricingStrategy = strategy;

            Instant now = clock.instant();
            if (!journal.isClean() || !state.getWarnings().isEmpty()) {
                Map<String, String> data = new LinkedHashMap<>();
                data.put("invalidLines", String.valueOf(journal.getInvalidLines().size()));
                data.put("replayWarnings", String.valueOf(state.getWarnings().size()));
                List<String> details = new ArrayList<>();
                for (JournalReadResult.InvalidLine line : journal.getInvalidLines()) {
                    details.add(line.toString());
                }
                details.addAll(state.getWarnings());
                data.put("details", String.join(" | ", details));
                publisher.publish(MarketEvents.marketEvent(MarketEventType.JOURNAL_RECOVERY, now,
                        MarketEvent.Outcome.FAILURE, "Lignes du journal ignorées lors de la reconstruction", data));
            }
            Map<String, String> data = new LinkedHashMap<>();
            data.put("storage", repository.getLocation());
            data.put("restoredOffers", String.valueOf(offers.size()));
            data.put("openOffers", String.valueOf(orderBook.size()));
            data.put("restoredTransactions", String.valueOf(transactions.size()));
            data.put("pricingStrategy", strategy.describe());
            data.putAll(cfg.toMap());
            publisher.publish(MarketEvents.marketEvent(MarketEventType.MARKET_STARTED, now,
                    MarketEvent.Outcome.SUCCESS, null, data));
            for (MarketEvent event : state.getMissingEvents()) {
                publisher.publish(event);
            }
            closeInterruptedTransactions(now);
            expireOffersLocked(now);
            running = true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Clôture les transactions interrompues par un arrêt brutal. Au statut PROPOSED, rien n'a été
     * payé : l'annulation suffit. Au statut ACCEPTED, le paiement a pu avoir lieu : par prudence, les
     * deux offres sont aussi annulées, afin de ne jamais exécuter le même échange deux fois.
     */
    private void closeInterruptedTransactions(Instant now) {
        for (Transaction tx : transactions.values()) {
            if (tx.getStatus().isTerminal()) {
                continue;
            }
            String reason = "Transaction interrompue par un arrêt brutal";
            if (tx.getStatus() == TransactionStatus.ACCEPTED) {
                reason += " pendant le règlement : vérifier les soldes, puis recréer les offres si besoin";
                cancelInterruptedOffer(offers.get(tx.getBuyOfferId()), tx, now);
                cancelInterruptedOffer(offers.get(tx.getSellOfferId()), tx, now);
            }
            Transaction updated = tx.copy();
            updated.cancel(now, reason);
            publisher.publish(MarketEvents.transactionEvent(MarketEventType.TRANSACTION_CANCELLED, updated, now,
                    "InterruptedTransaction"));
            tx.cancel(now, reason);
        }
    }

    private void cancelInterruptedOffer(Offer offer, Transaction tx, Instant now) {
        if (offer != null && offer.isOpen()) {
            cancelLocked(offer, "Transaction " + tx.getId() + " interrompue pendant le règlement", now);
        }
    }

    /**
     * Arrête le marché (journalise l'arrêt). Sans effet s'il n'est pas démarré.
     */
    public void stop() {
        lock.lock();
        try {
            if (!running) {
                return;
            }
            Map<String, String> data = new LinkedHashMap<>();
            data.put("openOffers", String.valueOf(orderBook.size()));
            data.put("transactions", String.valueOf(transactions.size()));
            publisher.publish(MarketEvents.marketEvent(MarketEventType.MARKET_STOPPED, clock.instant(),
                    MarketEvent.Outcome.SUCCESS, null, data));
            running = false;
        } finally {
            lock.unlock();
        }
    }

    /** @return {@code true} si le marché est démarré */
    public boolean isRunning() {
        return running;
    }

    // ================================================================ participants

    /**
     * Enregistre (ou remplace) un participant. Doit être appelé par le module Membres pour chaque
     * membre autorisé à échanger, à chaque démarrage de l'application.
     *
     * @param participant participant
     */
    public void registerParticipant(MarketParticipant participant) {
        participants.register(participant);
    }

    /**
     * @param participantId identifiant
     * @return {@code true} si le participant était enregistré
     */
    public boolean unregisterParticipant(String participantId) {
        return participants.unregister(participantId);
    }

    /**
     * @param participantId identifiant
     * @return le participant s'il est enregistré
     */
    public Optional<MarketParticipant> findParticipant(String participantId) {
        return participants.find(participantId);
    }

    /** @return les participants enregistrés */
    public List<MarketParticipant> getParticipants() {
        return participants.getAll();
    }

    // ===================================================================== offres

    /**
     * Soumet une offre valable pendant la durée par défaut de la configuration.
     *
     * @param participantId participant
     * @param type          achat ou vente
     * @param quantity      quantité (kWh)
     * @param limitPrice    prix limite (EUR/kWh)
     * @return une copie de l'offre créée
     * @throws InvalidOfferException        paramètres invalides ou participant inconnu
     * @throws ExpiredContractException     contrat du participant invalide
     * @throws InsufficientBalanceException solde insuffisant (achat, si la vérification est activée)
     * @throws InsufficientEnergyException  énergie insuffisante (vente, si la vérification est activée)
     */
    public Offer submitOffer(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice)
            throws InvalidOfferException, ExpiredContractException, InsufficientBalanceException,
            InsufficientEnergyException {
        return submitOffer(participantId, type, quantity, limitPrice, configuration.getDefaultOfferValidity());
    }

    /**
     * Soumet une offre valable pendant la durée indiquée.
     *
     * @param participantId participant
     * @param type          achat ou vente
     * @param quantity      quantité (kWh)
     * @param limitPrice    prix limite (EUR/kWh)
     * @param validity      durée de validité (strictement positive)
     * @return une copie de l'offre créée
     * @throws InvalidOfferException        paramètres invalides ou participant inconnu
     * @throws ExpiredContractException     contrat du participant invalide
     * @throws InsufficientBalanceException solde insuffisant
     * @throws InsufficientEnergyException  énergie insuffisante
     */
    public Offer submitOffer(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice,
                             Duration validity) throws InvalidOfferException, ExpiredContractException,
            InsufficientBalanceException, InsufficientEnergyException {
        lock.lock();
        try {
            Instant now = clock.instant();
            // une durée absente donne une expiration absente, refusée et journalisée par la validation
            return submitOfferLocked(participantId, type, quantity, limitPrice, now,
                    validity == null ? null : now.plus(validity));
        } finally {
            lock.unlock();
        }
    }

    /**
     * Soumet une offre expirant à la date indiquée.
     *
     * @param participantId participant
     * @param type          achat ou vente
     * @param quantity      quantité (kWh)
     * @param limitPrice    prix limite (EUR/kWh)
     * @param expiresAt     date d'expiration (dans le futur)
     * @return une copie de l'offre créée
     * @throws InvalidOfferException        paramètres invalides ou participant inconnu
     * @throws ExpiredContractException     contrat du participant invalide
     * @throws InsufficientBalanceException solde insuffisant
     * @throws InsufficientEnergyException  énergie insuffisante
     */
    public Offer submitOffer(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice,
                             Instant expiresAt) throws InvalidOfferException, ExpiredContractException,
            InsufficientBalanceException, InsufficientEnergyException {
        lock.lock();
        try {
            return submitOfferLocked(participantId, type, quantity, limitPrice, clock.instant(), expiresAt);
        } finally {
            lock.unlock();
        }
    }

    private Offer submitOfferLocked(String participantId, OfferType type, BigDecimal quantity, BigDecimal limitPrice,
                                    Instant now, Instant expiresAt) throws InvalidOfferException,
            ExpiredContractException, InsufficientBalanceException, InsufficientEnergyException {
        requireRunning();
        MarketConfiguration cfg = configuration;
        try {
            validator.validateOfferParameters(participantId, type, quantity, limitPrice, now, expiresAt, cfg);
            MarketParticipant participant = participants.require(participantId);
            validator.validateContract(participantId, now);
            if (cfg.isCheckResourcesOnSubmission()) {
                if (type == OfferType.BUY) {
                    validator.validateFunds(participant, Transaction.computeAmount(quantity, limitPrice));
                } else {
                    validator.validateEnergyAvailability(participantId, quantity);
                }
            }
        } catch (InvalidOfferException | ExpiredContractException | InsufficientBalanceException
                 | InsufficientEnergyException e) {
            publisher.publish(MarketEvents.offerRejected(participantId, type, quantity, limitPrice,
                    e.getErrorCode(), e.getMessage(), now));
            throw e;
        }
        Offer offer = Offer.create(participantId, type, quantity, limitPrice, now, expiresAt, nextOfferSequence);
        publisher.publish(MarketEvents.offerCreated(offer, now));
        nextOfferSequence++;
        offers.put(offer.getId(), offer);
        orderBook.add(offer);
        final OfferDTO dto = OfferDTO.from(offer);
        publisher.notifyListeners(l -> l.onOfferCreated(dto));
        Offer snapshot = offer.copy();
        if (cfg.isAutoMatchOnSubmit()) {
            runMatchingLocked();
            snapshot = offer.copy();
        }
        return snapshot;
    }

    /**
     * Annule une offre ouverte. L'offre quitte le carnet mais reste dans l'historique.
     *
     * @param offerId identifiant
     * @return une copie de l'offre annulée
     * @throws InvalidOfferException si l'offre est introuvable ou déjà clôturée
     */
    public Offer cancelOffer(String offerId) throws InvalidOfferException {
        return cancelOffer(offerId, "Annulation demandée par le participant");
    }

    /**
     * Annule une offre ouverte en précisant le motif.
     *
     * @param offerId identifiant
     * @param reason  motif enregistré dans le journal
     * @return une copie de l'offre annulée
     * @throws InvalidOfferException si l'offre est introuvable ou déjà clôturée
     */
    public Offer cancelOffer(String offerId, String reason) throws InvalidOfferException {
        lock.lock();
        try {
            requireRunning();
            Instant now = clock.instant();
            Offer offer = offerId == null ? null : offers.get(offerId);
            InvalidOfferException error = null;
            if (offer == null) {
                error = new InvalidOfferException("Offre introuvable : '" + offerId + "'", offerId);
            } else if (!offer.isOpen()) {
                error = new InvalidOfferException("L'offre " + offerId + " ne peut plus être annulée (statut "
                        + offer.getStatus() + ")", offerId);
            }
            if (error != null) {
                publisher.publish(MarketEvents.operationRejected("cancelOffer", offerId,
                        offer == null ? null : offer.getParticipantId(), error.getErrorCode(), error.getMessage(), now));
                throw error;
            }
            cancelLocked(offer, reason, now);
            return offer.copy();
        } finally {
            lock.unlock();
        }
    }

    private void cancelLocked(Offer offer, String reason, Instant now) {
        final OfferStatus previous = offer.getStatus();
        Offer updated = offer.copy();
        updated.cancel(now);
        publisher.publish(MarketEvents.offerCancelled(updated, previous, reason, now));
        offer.cancel(now);
        orderBook.remove(offer.getId());
        final OfferDTO dto = OfferDTO.from(offer);
        publisher.notifyListeners(l -> {
            l.onOfferCancelled(dto);
            l.onOfferStatusChanged(dto, previous);
        });
    }

    /**
     * Expire toutes les offres ouvertes dont la date d'expiration est atteinte.
     *
     * @return les copies des offres expirées
     */
    public List<Offer> expireOffers() {
        lock.lock();
        try {
            requireRunning();
            return expireOffersLocked(clock.instant());
        } finally {
            lock.unlock();
        }
    }

    private List<Offer> expireOffersLocked(Instant now) {
        List<Offer> expired = new ArrayList<>();
        for (Offer offer : orderBook.getExpiredOffers(now)) {
            OfferStatus previous = offer.getStatus();
            Offer updated = offer.copy();
            updated.expire(now);
            publisher.publish(MarketEvents.offerExpired(updated, previous, now));
            offer.expire(now);
            orderBook.remove(offer.getId());
            final OfferDTO dto = OfferDTO.from(offer);
            publisher.notifyListeners(l -> l.onOfferStatusChanged(dto, previous));
            expired.add(offer.copy());
        }
        return Collections.unmodifiableList(expired);
    }

    // =============================================================== appariement

    /**
     * Lance un cycle d'appariement : expire les offres périmées, puis apparie et exécute les
     * offres compatibles tant que possible (exécutions partielles comprises). Une paire dont
     * l'exécution échoue est exclue jusqu'à la fin du cycle.
     *
     * @return les transactions produites pendant ce cycle (exécutées, annulées ou rejetées)
     */
    public List<Transaction> runMatching() {
        lock.lock();
        try {
            requireRunning();
            return runMatchingLocked();
        } finally {
            lock.unlock();
        }
    }

    private List<Transaction> runMatchingLocked() {
        Instant start = clock.instant();
        expireOffersLocked(start);
        Map<String, String> startData = new LinkedHashMap<>();
        startData.put("buyOffers", String.valueOf(orderBook.getBuyOffers().size()));
        startData.put("sellOffers", String.valueOf(orderBook.getSellOffers().size()));
        startData.put("pricingStrategy", pricingStrategy.describe());
        publisher.publish(MarketEvents.marketEvent(MarketEventType.MATCHING_STARTED, start,
                MarketEvent.Outcome.INFO, null, startData));

        Set<String> excludedPairs = new HashSet<>();
        List<Transaction> produced = new ArrayList<>();
        int executed = 0;
        while (true) {
            Instant now = clock.instant();
            MarketContext context = orderBook.createContext(now, lastTradePrice);
            Optional<Match> next = matchingEngine.findNextMatch(orderBook, pricingStrategy, context, excludedPairs);
            if (!next.isPresent()) {
                break;
            }
            Match match = next.get();
            Offer buy = match.getBuyOffer();
            Offer sell = match.getSellOffer();
            Transaction tx = Transaction.propose(buy, sell, match.getQuantity(), match.getQuote().getPrice(),
                    match.getQuote().getStrategyName(), match.getQuote().getDetails(), now);
            publisher.publish(MarketEvents.offerMatched(buy, sell, tx.getId(), tx.getQuantity(), tx.getUnitPrice(), now));
            publisher.publish(MarketEvents.offerMatched(sell, buy, tx.getId(), tx.getQuantity(), tx.getUnitPrice(), now));
            publisher.publish(MarketEvents.transactionEvent(MarketEventType.TRANSACTION_PROPOSED, tx, now, null));
            transactions.put(tx.getId(), tx);

            ExecutionResult result;
            try {
                result = executor.execute(tx, buy, sell);
            } finally {
                orderBook.removeClosedOffers();
            }
            if (result.isSuccess()) {
                executed++;
                lastTradePrice = tx.getUnitPrice();
            } else {
                excludedPairs.add(match.getPairKey());
            }
            produced.add(tx.copy());
        }

        Map<String, String> endData = new LinkedHashMap<>();
        endData.put("transactions", String.valueOf(produced.size()));
        endData.put("executed", String.valueOf(executed));
        endData.put("failed", String.valueOf(produced.size() - executed));
        endData.put("remainingBuyOffers", String.valueOf(orderBook.getBuyOffers().size()));
        endData.put("remainingSellOffers", String.valueOf(orderBook.getSellOffers().size()));
        publisher.publish(MarketEvents.marketEvent(MarketEventType.MATCHING_COMPLETED, clock.instant(),
                MarketEvent.Outcome.SUCCESS, null, endData));
        return Collections.unmodifiableList(produced);
    }

    // ============================================================ configuration

    /**
     * Change la stratégie tarifaire (persistée dans la configuration et tracée dans le journal).
     * Les transactions passées conservent la stratégie avec laquelle elles ont été tarifées.
     *
     * @param strategy nouvelle stratégie (une stratégie personnalisée doit d'abord être déclarée avec
     *                 {@link PricingStrategies#register}, sinon elle ne pourrait pas être restaurée)
     * @throws IllegalArgumentException si la stratégie n'est pas restaurable
     */
    public void setPricingStrategy(PricingStrategy strategy) {
        Objects.requireNonNull(strategy, "strategy");
        PricingStrategies.create(strategy.getName(), strategy.getParameters()); // vérifie qu'elle est restaurable
        lock.lock();
        try {
            final String previous = pricingStrategy.describe();
            MarketConfiguration cfg = configuration.withPricingStrategy(strategy.getName(), strategy.getParameters());
            repository.saveConfiguration(cfg);
            Map<String, String> data = new LinkedHashMap<>();
            data.put(MarketEvents.PREVIOUS_STRATEGY, previous);
            data.put(MarketEvents.NEW_STRATEGY, strategy.describe());
            data.putAll(cfg.toMap());
            publisher.publish(MarketEvents.marketEvent(MarketEventType.PRICING_STRATEGY_CHANGED, clock.instant(),
                    MarketEvent.Outcome.SUCCESS, null, data));
            configuration = cfg;
            pricingStrategy = strategy;
            final String current = strategy.describe();
            publisher.notifyListeners(l -> l.onPricingStrategyChanged(previous, current));
        } finally {
            lock.unlock();
        }
    }

    /** @return la stratégie tarifaire active */
    public PricingStrategy getPricingStrategy() {
        return pricingStrategy;
    }

    /**
     * Remplace la configuration (persistée et tracée). Si la stratégie tarifaire change, elle est
     * instanciée et activée.
     *
     * @param newConfiguration nouvelle configuration
     * @throws IllegalArgumentException si la stratégie configurée est invalide
     */
    public void updateConfiguration(MarketConfiguration newConfiguration) {
        Objects.requireNonNull(newConfiguration, "newConfiguration");
        PricingStrategy strategy = PricingStrategies.create(newConfiguration.getPricingStrategyName(),
                newConfiguration.getPricingParameters());
        lock.lock();
        try {
            final String previous = pricingStrategy.describe();
            boolean strategyChanged = !previous.equals(strategy.describe());
            repository.saveConfiguration(newConfiguration);
            Map<String, String> data = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : configuration.toMap().entrySet()) {
                data.put("previous." + e.getKey(), e.getValue());
            }
            data.putAll(newConfiguration.toMap());
            publisher.publish(MarketEvents.marketEvent(MarketEventType.CONFIGURATION_CHANGED, clock.instant(),
                    MarketEvent.Outcome.SUCCESS, null, data));
            configuration = newConfiguration;
            pricingStrategy = strategy;
            if (strategyChanged) {
                final String current = strategy.describe();
                publisher.notifyListeners(l -> l.onPricingStrategyChanged(previous, current));
            }
        } finally {
            lock.unlock();
        }
    }

    /** @return la configuration active */
    public MarketConfiguration getConfiguration() {
        return configuration;
    }

    // ============================================================= consultation

    /**
     * @param offerId identifiant
     * @return une copie de l'offre (active ou historique)
     */
    public Optional<Offer> getOffer(String offerId) {
        lock.lock();
        try {
            Offer offer = offerId == null ? null : offers.get(offerId);
            return offer == null ? Optional.<Offer>empty() : Optional.of(offer.copy());
        } finally {
            lock.unlock();
        }
    }

    /** @return les offres ouvertes (achats puis ventes, par priorité) */
    public List<Offer> getActiveOffers() {
        lock.lock();
        try {
            return copyOffers(orderBook.getActiveOffers());
        } finally {
            lock.unlock();
        }
    }

    /** @return les offres d'achat ouvertes, par priorité */
    public List<Offer> getActiveBuyOffers() {
        lock.lock();
        try {
            return copyOffers(orderBook.getBuyOffers());
        } finally {
            lock.unlock();
        }
    }

    /** @return les offres de vente ouvertes, par priorité */
    public List<Offer> getActiveSellOffers() {
        lock.lock();
        try {
            return copyOffers(orderBook.getSellOffers());
        } finally {
            lock.unlock();
        }
    }

    /** @return toutes les offres connues, y compris annulées, expirées et exécutées (ordre de création) */
    public List<Offer> getAllOffers() {
        return findOffers(o -> true);
    }

    /** @return les offres clôturées (exécutées, annulées, expirées) */
    public List<Offer> getClosedOffers() {
        return findOffers(o -> !o.isOpen());
    }

    /**
     * @param participantId participant
     * @return toutes les offres du participant (historique compris)
     */
    public List<Offer> getOffersByParticipant(String participantId) {
        return findOffers(o -> o.getParticipantId().equals(participantId));
    }

    /**
     * @param status statut recherché
     * @return les offres ayant ce statut
     */
    public List<Offer> getOffersByStatus(OfferStatus status) {
        return findOffers(o -> o.getStatus() == status);
    }

    /**
     * @param transactionId identifiant
     * @return une copie de la transaction
     */
    public Optional<Transaction> getTransaction(String transactionId) {
        lock.lock();
        try {
            Transaction tx = transactionId == null ? null : transactions.get(transactionId);
            return tx == null ? Optional.<Transaction>empty() : Optional.of(tx.copy());
        } finally {
            lock.unlock();
        }
    }

    /** @return toutes les transactions (tous statuts, ordre de création) */
    public List<Transaction> getTransactions() {
        return findTransactions(t -> true);
    }

    /**
     * @param participantId participant
     * @return les transactions où il est acheteur ou vendeur
     */
    public List<Transaction> getTransactionsByParticipant(String participantId) {
        return findTransactions(t -> t.involves(participantId));
    }

    /**
     * @param from début inclus ({@code null} = sans borne)
     * @param to   fin exclue ({@code null} = sans borne)
     * @return les transactions créées dans l'intervalle
     */
    public List<Transaction> getTransactionsBetween(Instant from, Instant to) {
        return findTransactions(t -> (from == null || !t.getCreatedAt().isBefore(from))
                && (to == null || t.getCreatedAt().isBefore(to)));
    }

    /** @return l'état courant du carnet, tel que vu par les stratégies tarifaires */
    public MarketContext getMarketContext() {
        lock.lock();
        try {
            return orderBook.createContext(clock.instant(), lastTradePrice);
        } finally {
            lock.unlock();
        }
    }

    /** @return les statistiques du marché */
    public MarketStatisticsDTO getStatistics() {
        lock.lock();
        try {
            return MarketStatisticsCalculator.compute(clock.instant(), running, pricingStrategy.describe(), orderBook,
                    offers.values(), transactions.values(), lastTradePrice,
                    repository.readJournal().getEvents().size());
        } finally {
            lock.unlock();
        }
    }

    /** @return le service de consultation de l'historique (lecture seule) */
    public MarketHistoryService getHistoryService() {
        return historyService;
    }

    /** @return la disponibilité énergétique utilisée par le marché (port Équipements) */
    public EnergyAvailabilityProvider getEnergyProvider() {
        return energyProvider;
    }

    /**
     * @param listener observateur à ajouter
     */
    public void addListener(MarketEventListener listener) {
        publisher.addListener(listener);
    }

    /**
     * @param listener observateur à retirer
     * @return {@code true} s'il était enregistré
     */
    public boolean removeListener(MarketEventListener listener) {
        return publisher.removeListener(listener);
    }

    // ================================================================== outils

    private void requireRunning() {
        if (!running) {
            throw new IllegalStateException("Le marché n'est pas démarré (appeler start())");
        }
    }

    private List<Offer> findOffers(Predicate<Offer> predicate) {
        lock.lock();
        try {
            List<Offer> result = new ArrayList<>();
            for (Offer offer : offers.values()) {
                if (predicate.test(offer)) {
                    result.add(offer.copy());
                }
            }
            return Collections.unmodifiableList(result);
        } finally {
            lock.unlock();
        }
    }

    private List<Transaction> findTransactions(Predicate<Transaction> predicate) {
        lock.lock();
        try {
            List<Transaction> result = new ArrayList<>();
            for (Transaction tx : transactions.values()) {
                if (predicate.test(tx)) {
                    result.add(tx.copy());
                }
            }
            return Collections.unmodifiableList(result);
        } finally {
            lock.unlock();
        }
    }

    private static List<Offer> copyOffers(List<Offer> source) {
        List<Offer> result = new ArrayList<>(source.size());
        for (Offer offer : source) {
            result.add(offer.copy());
        }
        return Collections.unmodifiableList(result);
    }
}
