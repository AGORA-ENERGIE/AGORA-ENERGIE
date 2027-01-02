package fr.ensta.agoraenergie.market.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Fabrique des événements du journal et décodage des instantanés qu'ils contiennent.
 * <p>
 * L'encodage (offre/transaction → données d'événement) et le décodage (données → offre/
 * transaction) sont regroupés ici pour garantir leur cohérence (principe DRY) : tout événement
 * relatif à une offre contient un instantané complet de l'offre <em>après</em> l'opération,
 * et tout événement de transaction contient un instantané complet de la transaction. La
 * reconstruction de l'état du marché consiste donc à rejouer ces instantanés dans l'ordre.
 */
public final class MarketEvents {

    // --- Clés d'instantané d'offre ---
    /** Type d'offre (BUY/SELL). */
    public static final String OFFER_TYPE = "offerType";
    /** Participant émetteur de l'offre. */
    public static final String OFFER_PARTICIPANT_ID = "offerParticipantId";
    /** Quantité initiale. */
    public static final String INITIAL_QUANTITY = "initialQuantity";
    /** Quantité restante. */
    public static final String REMAINING_QUANTITY = "remainingQuantity";
    /** Prix limite. */
    public static final String LIMIT_PRICE = "limitPrice";
    /** Date de création de l'offre. */
    public static final String OFFER_CREATED_AT = "offerCreatedAt";
    /** Date d'expiration de l'offre. */
    public static final String OFFER_EXPIRES_AT = "offerExpiresAt";
    /** Statut de l'offre. */
    public static final String OFFER_STATUS = "offerStatus";
    /** Statut précédent de l'offre. */
    public static final String PREVIOUS_STATUS = "previousStatus";
    /** Numéro d'ordre d'arrivée de l'offre. */
    public static final String OFFER_SEQUENCE = "offerSequence";
    /** Date de dernière mise à jour de l'offre. */
    public static final String OFFER_UPDATED_AT = "offerUpdatedAt";
    /** Quantité exécutée lors de l'opération. */
    public static final String FILLED_QUANTITY = "filledQuantity";
    /** Offre contrepartie lors d'un appariement. */
    public static final String COUNTERPART_OFFER_ID = "counterpartOfferId";
    /** Participant contrepartie lors d'un appariement. */
    public static final String COUNTERPART_PARTICIPANT_ID = "counterpartParticipantId";
    /** Quantité demandée lors d'une soumission refusée. */
    public static final String REQUESTED_QUANTITY = "requestedQuantity";

    // --- Clés d'instantané de transaction ---
    /** Offre d'achat. */
    public static final String BUY_OFFER_ID = "buyOfferId";
    /** Offre de vente. */
    public static final String SELL_OFFER_ID = "sellOfferId";
    /** Acheteur. */
    public static final String BUYER_ID = "buyerId";
    /** Vendeur. */
    public static final String SELLER_ID = "sellerId";
    /** Quantité échangée. */
    public static final String QUANTITY = "quantity";
    /** Prix unitaire appliqué. */
    public static final String UNIT_PRICE = "unitPrice";
    /** Montant total. */
    public static final String TOTAL_AMOUNT = "totalAmount";
    /** Statut de la transaction. */
    public static final String TRANSACTION_STATUS = "transactionStatus";
    /** Stratégie tarifaire utilisée. */
    public static final String PRICING_STRATEGY = "pricingStrategy";
    /** Détail du calcul de prix. */
    public static final String PRICING_DETAILS = "pricingDetails";
    /** Pertes réseau. */
    public static final String ENERGY_LOSSES = "energyLosses";
    /** Date de création de la transaction. */
    public static final String TRANSACTION_CREATED_AT = "transactionCreatedAt";
    /** Date de dernière mise à jour de la transaction. */
    public static final String TRANSACTION_UPDATED_AT = "transactionUpdatedAt";
    /** Motif d'annulation/rejet de la transaction. */
    public static final String STATUS_REASON = "statusReason";

    // --- Clés génériques ---
    /** Type d'erreur métier (nom de l'exception). */
    public static final String ERROR_TYPE = "errorType";
    /** Opération concernée. */
    public static final String OPERATION = "operation";
    /** Ancienne stratégie tarifaire. */
    public static final String PREVIOUS_STRATEGY = "previousStrategy";
    /** Nouvelle stratégie tarifaire. */
    public static final String NEW_STRATEGY = "newStrategy";

    private MarketEvents() {
    }

    // ------------------------------------------------------------------ offres

    /**
     * @param offer offre créée
     * @param at    horodatage
     * @return l'événement {@link MarketEventType#OFFER_CREATED}
     */
    public static MarketEvent offerCreated(Offer offer, Instant at) {
        return offerEvent(MarketEventType.OFFER_CREATED, offer, at, MarketEvent.Outcome.SUCCESS, null).build();
    }

    /**
     * @param participantId participant ayant soumis l'offre
     * @param type          type d'offre demandé
     * @param quantity      quantité demandée
     * @param limitPrice    prix demandé
     * @param errorType     type d'erreur (nom de l'exception)
     * @param reason        motif du refus
     * @param at            horodatage
     * @return l'événement {@link MarketEventType#OFFER_REJECTED}
     */
    public static MarketEvent offerRejected(String participantId, OfferType type, BigDecimal quantity,
                                            BigDecimal limitPrice, String errorType, String reason, Instant at) {
        return MarketEvent.builder(MarketEventType.OFFER_REJECTED, at)
                .participantId(participantId)
                .outcome(MarketEvent.Outcome.FAILURE)
                .reason(reason)
                .put(OFFER_TYPE, type)
                .put(REQUESTED_QUANTITY, quantity)
                .put(LIMIT_PRICE, limitPrice)
                .put(ERROR_TYPE, errorType)
                .put(OPERATION, "submitOffer")
                .build();
    }

    /**
     * @param offer         offre appariée (état avant exécution)
     * @param counterpart   offre contrepartie
     * @param transactionId transaction proposée
     * @param quantity      quantité appariée
     * @param price         prix proposé
     * @param at            horodatage
     * @return l'événement {@link MarketEventType#OFFER_MATCHED}
     */
    public static MarketEvent offerMatched(Offer offer, Offer counterpart, String transactionId,
                                           BigDecimal quantity, BigDecimal price, Instant at) {
        return offerEvent(MarketEventType.OFFER_MATCHED, offer, at, MarketEvent.Outcome.SUCCESS, null)
                .transactionId(transactionId)
                .put(COUNTERPART_OFFER_ID, counterpart.getId())
                .put(COUNTERPART_PARTICIPANT_ID, counterpart.getParticipantId())
                .put(QUANTITY, quantity)
                .put(UNIT_PRICE, price)
                .build();
    }

    /**
     * @param offer          offre après exécution
     * @param previousStatus statut avant exécution
     * @param transactionId  transaction exécutée
     * @param filledQuantity quantité exécutée
     * @param at             horodatage
     * @return {@link MarketEventType#OFFER_FILLED} ou {@link MarketEventType#OFFER_PARTIALLY_FILLED}
     */
    public static MarketEvent offerFilled(Offer offer, OfferStatus previousStatus, String transactionId,
                                          BigDecimal filledQuantity, Instant at) {
        MarketEventType type = offer.getStatus() == OfferStatus.FILLED
                ? MarketEventType.OFFER_FILLED : MarketEventType.OFFER_PARTIALLY_FILLED;
        return offerEvent(type, offer, at, MarketEvent.Outcome.SUCCESS, null)
                .transactionId(transactionId)
                .put(PREVIOUS_STATUS, previousStatus)
                .put(FILLED_QUANTITY, filledQuantity)
                .build();
    }

    /**
     * @param offer          offre après annulation
     * @param previousStatus statut avant annulation
     * @param reason         motif d'annulation
     * @param at             horodatage
     * @return l'événement {@link MarketEventType#OFFER_CANCELLED}
     */
    public static MarketEvent offerCancelled(Offer offer, OfferStatus previousStatus, String reason, Instant at) {
        return offerEvent(MarketEventType.OFFER_CANCELLED, offer, at, MarketEvent.Outcome.SUCCESS, reason)
                .put(PREVIOUS_STATUS, previousStatus)
                .build();
    }

    /**
     * @param offer          offre après expiration
     * @param previousStatus statut avant expiration
     * @param at             horodatage
     * @return l'événement {@link MarketEventType#OFFER_EXPIRED}
     */
    public static MarketEvent offerExpired(Offer offer, OfferStatus previousStatus, Instant at) {
        return offerEvent(MarketEventType.OFFER_EXPIRED, offer, at, MarketEvent.Outcome.INFO,
                "Date d'expiration atteinte (" + offer.getExpiresAt() + ")")
                .put(PREVIOUS_STATUS, previousStatus)
                .build();
    }

    private static MarketEvent.Builder offerEvent(MarketEventType type, Offer offer, Instant at,
                                                  MarketEvent.Outcome outcome, String reason) {
        return MarketEvent.builder(type, at)
                .offerId(offer.getId())
                .participantId(offer.getParticipantId())
                .outcome(outcome)
                .reason(reason)
                .putAll(offerSnapshot(offer));
    }

    /**
     * @param offer offre
     * @return l'instantané complet de l'offre sous forme de données textuelles
     */
    public static Map<String, String> offerSnapshot(Offer offer) {
        return MarketEvent.builder(MarketEventType.OFFER_CREATED, offer.getCreatedAt())
                .put(OFFER_PARTICIPANT_ID, offer.getParticipantId())
                .put(OFFER_TYPE, offer.getType())
                .put(INITIAL_QUANTITY, offer.getInitialQuantity())
                .put(REMAINING_QUANTITY, offer.getRemainingQuantity())
                .put(LIMIT_PRICE, offer.getLimitPrice())
                .put(OFFER_CREATED_AT, offer.getCreatedAt())
                .put(OFFER_EXPIRES_AT, offer.getExpiresAt())
                .put(OFFER_STATUS, offer.getStatus())
                .put(OFFER_SEQUENCE, offer.getSequence())
                .put(OFFER_UPDATED_AT, offer.getLastUpdatedAt())
                .build().getData();
    }

    /**
     * @param event événement
     * @return {@code true} si l'événement contient un instantané d'offre exploitable
     */
    public static boolean hasOfferSnapshot(MarketEvent event) {
        return event.getOfferId().isPresent() && event.getData().containsKey(OFFER_STATUS)
                && event.getData().containsKey(OFFER_SEQUENCE);
    }

    /**
     * Reconstruit l'offre décrite par un événement.
     *
     * @param event événement contenant un instantané d'offre
     * @return l'offre reconstruite
     * @throws IllegalArgumentException si l'instantané est incomplet ou incohérent
     */
    public static Offer offerFromEvent(MarketEvent event) {
        Map<String, String> d = event.getData();
        return Offer.restore(event.getOfferId().orElseThrow(() -> new IllegalArgumentException("offerId absent")),
                require(d, OFFER_PARTICIPANT_ID),
                OfferType.valueOf(require(d, OFFER_TYPE)),
                new BigDecimal(require(d, INITIAL_QUANTITY)),
                new BigDecimal(require(d, REMAINING_QUANTITY)),
                new BigDecimal(require(d, LIMIT_PRICE)),
                Instant.parse(require(d, OFFER_CREATED_AT)),
                Instant.parse(require(d, OFFER_EXPIRES_AT)),
                Long.parseLong(require(d, OFFER_SEQUENCE)),
                OfferStatus.valueOf(require(d, OFFER_STATUS)),
                d.containsKey(OFFER_UPDATED_AT) ? Instant.parse(d.get(OFFER_UPDATED_AT)) : null);
    }

    // ------------------------------------------------------------ transactions

    /**
     * @param type        type d'événement de transaction
     * @param transaction transaction (état après l'opération)
     * @param at          horodatage
     * @param errorType   type d'erreur éventuel, peut être {@code null}
     * @return l'événement contenant l'instantané complet de la transaction
     */
    public static MarketEvent transactionEvent(MarketEventType type, Transaction transaction, Instant at,
                                               String errorType) {
        MarketEvent.Outcome outcome;
        switch (transaction.getStatus()) {
            case CANCELLED:
            case REJECTED_NETWORK:
                outcome = MarketEvent.Outcome.FAILURE;
                break;
            default:
                outcome = MarketEvent.Outcome.SUCCESS;
        }
        return MarketEvent.builder(type, at)
                .transactionId(transaction.getId())
                .participantId(transaction.getBuyerId())
                .outcome(outcome)
                .reason(transaction.getStatusReason())
                .put(BUY_OFFER_ID, transaction.getBuyOfferId())
                .put(SELL_OFFER_ID, transaction.getSellOfferId())
                .put(BUYER_ID, transaction.getBuyerId())
                .put(SELLER_ID, transaction.getSellerId())
                .put(QUANTITY, transaction.getQuantity())
                .put(UNIT_PRICE, transaction.getUnitPrice())
                .put(TOTAL_AMOUNT, transaction.getTotalAmount())
                .put(TRANSACTION_STATUS, transaction.getStatus())
                .put(PRICING_STRATEGY, transaction.getPricingStrategy())
                .put(PRICING_DETAILS, transaction.getPricingDetails())
                .put(ENERGY_LOSSES, transaction.getEnergyLosses())
                .put(TRANSACTION_CREATED_AT, transaction.getCreatedAt())
                .put(TRANSACTION_UPDATED_AT, transaction.getLastUpdatedAt())
                .put(STATUS_REASON, transaction.getStatusReason())
                .put(ERROR_TYPE, errorType)
                .build();
    }

    /**
     * @param event événement
     * @return {@code true} si l'événement contient un instantané de transaction exploitable
     */
    public static boolean hasTransactionSnapshot(MarketEvent event) {
        return event.getTransactionId().isPresent() && event.getData().containsKey(TRANSACTION_STATUS)
                && event.getData().containsKey(BUY_OFFER_ID);
    }

    /**
     * Reconstruit la transaction décrite par un événement.
     *
     * @param event événement contenant un instantané de transaction
     * @return la transaction reconstruite
     * @throws IllegalArgumentException si l'instantané est incomplet ou incohérent
     */
    public static Transaction transactionFromEvent(MarketEvent event) {
        Map<String, String> d = event.getData();
        return Transaction.restore(
                event.getTransactionId().orElseThrow(() -> new IllegalArgumentException("transactionId absent")),
                require(d, BUY_OFFER_ID),
                require(d, SELL_OFFER_ID),
                require(d, BUYER_ID),
                require(d, SELLER_ID),
                new BigDecimal(require(d, QUANTITY)),
                new BigDecimal(require(d, UNIT_PRICE)),
                Instant.parse(require(d, TRANSACTION_CREATED_AT)),
                d.get(PRICING_STRATEGY),
                d.get(PRICING_DETAILS),
                TransactionStatus.valueOf(require(d, TRANSACTION_STATUS)),
                d.containsKey(TRANSACTION_UPDATED_AT) ? Instant.parse(d.get(TRANSACTION_UPDATED_AT)) : null,
                d.get(STATUS_REASON),
                d.containsKey(ENERGY_LOSSES) ? new BigDecimal(d.get(ENERGY_LOSSES)) : null);
    }

    // ------------------------------------------------------------------ marché

    /**
     * @param type    type d'événement de marché
     * @param at      horodatage
     * @param outcome résultat
     * @param reason  motif éventuel
     * @param data    données descriptives
     * @return l'événement de marché
     */
    public static MarketEvent marketEvent(MarketEventType type, Instant at, MarketEvent.Outcome outcome,
                                          String reason, Map<String, String> data) {
        return MarketEvent.builder(type, at).outcome(outcome).reason(reason).putAll(data).build();
    }

    /**
     * @param operation     opération refusée
     * @param offerId       offre concernée, peut être {@code null}
     * @param participantId participant concerné, peut être {@code null}
     * @param errorType     type d'erreur
     * @param reason        motif
     * @param at            horodatage
     * @return l'événement {@link MarketEventType#OPERATION_REJECTED}
     */
    public static MarketEvent operationRejected(String operation, String offerId, String participantId,
                                                String errorType, String reason, Instant at) {
        return MarketEvent.builder(MarketEventType.OPERATION_REJECTED, at)
                .offerId(offerId)
                .participantId(participantId)
                .outcome(MarketEvent.Outcome.FAILURE)
                .reason(reason)
                .put(OPERATION, operation)
                .put(ERROR_TYPE, errorType)
                .build();
    }

    private static String require(Map<String, String> data, String key) {
        String value = data.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Donnée obligatoire absente : " + key);
        }
        return value;
    }
}
