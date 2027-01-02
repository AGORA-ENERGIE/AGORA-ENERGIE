package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.GridCapacityException;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.MarketException;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.MarketEvents;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;
import fr.ensta.agoraenergie.market.ports.GridCapacityProvider;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Exécute les transactions proposées par le moteur d'appariement.
 *
 * <h2>Déroulement</h2>
 * <ol>
 *     <li><b>Validations préalables</b> : offres toujours exécutables, participants connus,
 *     contrats valides, fonds suffisants ;</li>
 *     <li><b>Réservation</b> de l'énergie du vendeur → statut {@code ACCEPTED} ;</li>
 *     <li><b>Validation finale du réseau</b> (capacité, transfert autorisé) et calcul des pertes ;</li>
 *     <li><b>Règlement</b> : débit de l'acheteur, crédit du vendeur, confirmation (consommation)
 *     de la réservation d'énergie ;</li>
 *     <li><b>Mise à jour</b> des quantités restantes des offres → statut {@code EXECUTED} ;</li>
 *     <li><b>Enregistrement</b> des événements dans le journal et notification des observateurs.</li>
 * </ol>
 *
 * <h2>Cohérence</h2>
 * Aucun mouvement d'argent n'a lieu avant que l'énergie soit réservée et que le réseau ait validé
 * le transfert. En cas d'échec, la réservation est libérée et les mouvements déjà effectués sont
 * compensés (remboursement de l'acheteur, reprise du crédit vendeur) : un acheteur n'est jamais
 * débité pour une énergie non livrée. Un échec métier conduit à {@code CANCELLED} ou
 * {@code REJECTED_NETWORK} avec le motif (ex. {@code InsufficientEnergyException} lors de la
 * réservation → {@code CANCELLED}) ; une erreur technique d'un port est compensée puis relancée.
 * Une fois le règlement terminé, l'échange est définitif : si le journal est indisponible, les
 * événements sont mis en attente ({@link MarketEventPublisher#publishCommitted}).
 *
 * <h2>Concurrence</h2>
 * Les exécutions sont sérialisées par un verrou ; une transaction déjà traitée ne peut pas être
 * exécutée une seconde fois ({@link IllegalStateException}).
 */
public final class TransactionExecutor {

    private static final System.Logger LOGGER = System.getLogger(TransactionExecutor.class.getName());

    private final ReentrantLock lock = new ReentrantLock();
    private final Set<String> processedTransactionIds = ConcurrentHashMap.newKeySet();
    private final MarketValidator validator;
    private final ParticipantRegistry participants;
    private final EnergyAvailabilityProvider energyProvider;
    private final GridCapacityProvider gridProvider;
    private final MarketEventPublisher publisher;
    private final Clock clock;

    /**
     * @param validator      validations métier
     * @param participants   registre des participants
     * @param energyProvider port Équipements
     * @param gridProvider   port Réseau
     * @param publisher      publication des événements
     * @param clock          horloge
     */
    public TransactionExecutor(MarketValidator validator, ParticipantRegistry participants,
                               EnergyAvailabilityProvider energyProvider, GridCapacityProvider gridProvider,
                               MarketEventPublisher publisher, Clock clock) {
        this.validator = Objects.requireNonNull(validator, "validator");
        this.participants = Objects.requireNonNull(participants, "participants");
        this.energyProvider = Objects.requireNonNull(energyProvider, "energyProvider");
        this.gridProvider = Objects.requireNonNull(gridProvider, "gridProvider");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Exécute une transaction au statut {@code PROPOSED}.
     *
     * @param transaction transaction proposée (modifiée en place)
     * @param buyOffer    offre d'achat (instance du marché, modifiée en place)
     * @param sellOffer   offre de vente (instance du marché, modifiée en place)
     * @return le résultat ; en cas d'échec métier, la cause est disponible via {@link ExecutionResult#getFailure()}
     * @throws IllegalStateException si la transaction a déjà été traitée (protection contre la double exécution)
     * @throws RuntimeException      erreur technique d'un port ou de la persistance avant la fin du règlement (après compensation)
     */
    public ExecutionResult execute(Transaction transaction, Offer buyOffer, Offer sellOffer) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(buyOffer, "buyOffer");
        Objects.requireNonNull(sellOffer, "sellOffer");
        lock.lock();
        try {
            if (transaction.getStatus() != TransactionStatus.PROPOSED
                    || !processedTransactionIds.add(transaction.getId())) {
                throw new IllegalStateException("La transaction " + transaction.getId()
                        + " a déjà été traitée (statut " + transaction.getStatus() + ")");
            }
            return doExecute(transaction, buyOffer, sellOffer);
        } finally {
            lock.unlock();
        }
    }

    private ExecutionResult doExecute(Transaction tx, Offer buy, Offer sell) {
        String reservationId = null;
        BigDecimal losses;
        try {
            // 1. Validations préalables
            Instant now = clock.instant();
            validator.validateExecution(buy, sell, tx.getQuantity(), tx.getUnitPrice(), now);
            MarketParticipant buyer = participants.require(tx.getBuyerId());
            MarketParticipant seller = participants.require(tx.getSellerId());
            validator.validateTradeContracts(tx.getBuyerId(), tx.getSellerId(), tx.getQuantity(), now);
            validator.validateFunds(buyer, tx.getTotalAmount());

            // 2. Réservation de l'énergie (ACCEPTED est écrit avant tout mouvement d'argent)
            reservationId = energyProvider.reserveEnergy(tx.getSellerId(), tx.getQuantity());
            tx.accept(clock.instant());
            publisher.publish(MarketEvents.transactionEvent(MarketEventType.TRANSACTION_ACCEPTED, tx,
                    tx.getLastUpdatedAt(), null));

            // 3. Validation finale du réseau
            validator.validateGridTransfer(tx.getSellerId(), tx.getBuyerId(), tx.getQuantity());
            losses = gridProvider.computeLosses(tx.getSellerId(), tx.getBuyerId(), tx.getQuantity());

            // 4. Règlement (avec compensation en cas d'échec) : dernière étape pouvant échouer
            settle(tx, buyer, seller, reservationId);
        } catch (GridCapacityException e) {
            releaseQuietly(reservationId);
            tx.rejectByNetwork(clock.instant(), e.getMessage());
            recordFailure(tx, MarketEventType.TRANSACTION_REJECTED_NETWORK, e.getErrorCode());
            return ExecutionResult.failure(tx.copy(), e);
        } catch (MarketException e) {
            releaseQuietly(reservationId);
            tx.cancel(clock.instant(), e.getMessage());
            recordFailure(tx, MarketEventType.TRANSACTION_CANCELLED, e.getErrorCode());
            return ExecutionResult.failure(tx.copy(), e);
        } catch (RuntimeException e) {
            releaseQuietly(reservationId);
            tx.cancel(clock.instant(), "Erreur technique : " + e.getClass().getSimpleName() + " - " + e.getMessage());
            recordFailure(tx, MarketEventType.TRANSACTION_CANCELLED, e.getClass().getSimpleName());
            throw e;
        }
        return complete(tx, buy, sell, losses);
    }

    /**
     * Enregistre une transaction réglée. À partir d'ici l'échange est définitif : une panne du journal
     * ou du module Réseau ne doit ni l'annuler ni rouvrir les offres (sinon l'acheteur paierait deux fois).
     */
    private ExecutionResult complete(Transaction tx, Offer buy, Offer sell, BigDecimal losses) {
        // 5. Mise à jour des offres et de la transaction
        Instant executedAt = clock.instant();
        OfferStatus previousBuy = buy.getStatus();
        OfferStatus previousSell = sell.getStatus();
        buy.fill(tx.getQuantity(), executedAt);
        sell.fill(tx.getQuantity(), executedAt);
        tx.execute(executedAt, losses);

        // 6. Enregistrement et notifications
        publisher.publishCommitted(MarketEvents.transactionEvent(MarketEventType.TRANSACTION_EXECUTED, tx, executedAt, null));
        publisher.publishCommitted(MarketEvents.offerFilled(buy, previousBuy, tx.getId(), tx.getQuantity(), executedAt));
        publisher.publishCommitted(MarketEvents.offerFilled(sell, previousSell, tx.getId(), tx.getQuantity(), executedAt));
        notifyGrid(tx);
        notifyOfferChange(buy, previousBuy);
        notifyOfferChange(sell, previousSell);
        final TransactionDTO dto = TransactionDTO.from(tx);
        publisher.notifyListeners(l -> l.onTransactionExecuted(dto));
        return ExecutionResult.success(tx.copy());
    }

    private void notifyGrid(Transaction tx) {
        try {
            gridProvider.recordTransfer(tx.getSellerId(), tx.getBuyerId(), tx.getQuantity());
        } catch (RuntimeException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Le réseau n'a pas enregistré le transfert " + tx.getId(), e);
            publisher.publishCommitted(MarketEvents.operationRejected("recordTransfer", null, tx.getBuyerId(),
                    e.getClass().getSimpleName(), "Transfert exécuté mais non enregistré par le réseau : "
                            + e.getMessage(), clock.instant()).toBuilder().transactionId(tx.getId()).build());
        }
    }

    /**
     * Débit acheteur → crédit vendeur → confirmation de la réservation, avec compensation.
     */
    private void settle(Transaction tx, MarketParticipant buyer, MarketParticipant seller, String reservationId)
            throws InsufficientBalanceException {
        BigDecimal amount = tx.getTotalAmount();
        if (amount.signum() == 0) { // micro-échange arrondi à 0,00 EUR : aucun mouvement d'argent
            energyProvider.confirmReservation(reservationId);
            return;
        }
        buyer.debit(amount);
        try {
            seller.credit(amount);
        } catch (RuntimeException e) {
            buyer.credit(amount);
            throw e;
        }
        try {
            energyProvider.confirmReservation(reservationId);
        } catch (RuntimeException e) {
            try {
                seller.debit(amount);
            } catch (InsufficientBalanceException | RuntimeException compensationError) {
                e.addSuppressed(compensationError);
            }
            buyer.credit(amount);
            throw e;
        }
    }

    private void recordFailure(Transaction tx, MarketEventType type, String errorCode) {
        publisher.publishCommitted(MarketEvents.transactionEvent(type, tx, tx.getLastUpdatedAt(), errorCode));
        final TransactionDTO dto = TransactionDTO.from(tx);
        final String reason = tx.getStatusReason();
        publisher.notifyListeners(l -> l.onTransactionRejected(dto, reason));
    }

    private void notifyOfferChange(Offer offer, final OfferStatus previous) {
        final OfferDTO dto = OfferDTO.from(offer);
        publisher.notifyListeners(l -> l.onOfferStatusChanged(dto, previous));
    }

    private void releaseQuietly(String reservationId) {
        if (reservationId == null) {
            return;
        }
        try {
            energyProvider.releaseReservation(reservationId);
        } catch (RuntimeException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Impossible de libérer la réservation " + reservationId, e);
        }
    }

    /**
     * @param transactionId identifiant
     * @return {@code true} si cette transaction a déjà été traitée par l'exécuteur
     */
    public boolean isProcessed(String transactionId) {
        return processedTransactionIds.contains(transactionId);
    }
}
