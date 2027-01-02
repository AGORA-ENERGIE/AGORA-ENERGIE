package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.Transaction;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Consultation en lecture seule de l'historique complet du marché.
 * <p>
 * Ce service s'appuie uniquement sur le {@link MarketRepository} : il peut donc être utilisé
 * sans démarrer le marché (ex. outil d'audit, écran d'historique). Aucune méthode ne modifie
 * ni ne supprime de données. Les listes retournées sont non modifiables.
 */
public final class MarketHistoryService {

    private final MarketRepository repository;
    private final MarketStateReconstructor reconstructor = new MarketStateReconstructor();

    /**
     * @param repository dépôt contenant le journal
     */
    public MarketHistoryService(MarketRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /** @return tous les événements, dans l'ordre chronologique d'écriture */
    public List<MarketEvent> getFullHistory() {
        return repository.readJournal().getEvents();
    }

    /**
     * @param types types recherchés
     * @return les événements de ces types
     */
    public List<MarketEvent> getEventsByType(MarketEventType... types) {
        final Set<MarketEventType> wanted = types.length == 0
                ? EnumSet.noneOf(MarketEventType.class) : EnumSet.copyOf(Arrays.asList(types));
        return filter(e -> wanted.contains(e.getType()));
    }

    /**
     * @param category famille recherchée
     * @return les événements de cette famille
     */
    public List<MarketEvent> getEventsByCategory(MarketEventType.Category category) {
        return filter(e -> e.getType().getCategory() == category);
    }

    /**
     * @param offerId identifiant d'offre
     * @return l'historique complet de l'offre (création, appariements, exécutions, annulation...)
     */
    public List<MarketEvent> getOfferHistory(String offerId) {
        return filter(e -> offerId != null && offerId.equals(e.getOfferId().orElse(null)));
    }

    /**
     * @param transactionId identifiant de transaction
     * @return l'historique complet de la transaction
     */
    public List<MarketEvent> getTransactionHistory(String transactionId) {
        return filter(e -> transactionId != null && transactionId.equals(e.getTransactionId().orElse(null)));
    }

    /**
     * @param participantId identifiant de participant
     * @return les événements concernant ce participant (émetteur, acheteur ou vendeur)
     */
    public List<MarketEvent> getParticipantHistory(String participantId) {
        return filter(e -> e.concernsParticipant(participantId));
    }

    /**
     * @param from début inclus
     * @param to   fin exclue
     * @return les événements horodatés dans {@code [from, to[}
     */
    public List<MarketEvent> getEventsBetween(Instant from, Instant to) {
        return filter(e -> inRange(e.getTimestamp(), from, to));
    }

    /**
     * @param outcome résultat recherché
     * @return les événements ayant ce résultat (ex. tous les échecs)
     */
    public List<MarketEvent> getEventsByOutcome(MarketEvent.Outcome outcome) {
        return filter(e -> e.getOutcome() == outcome);
    }

    /** @return l'état reconstruit à partir du journal (instances neuves, sans effet sur le marché) */
    public MarketState rebuildState() {
        return reconstructor.rebuild(getFullHistory());
    }

    /** @return toutes les offres ayant existé, y compris annulées, expirées et exécutées */
    public List<Offer> getAllOffers() {
        return Collections.unmodifiableList(new ArrayList<>(rebuildState().getOffers().values()));
    }

    /** @return les offres clôturées (exécutées, annulées ou expirées) */
    public List<Offer> getClosedOffers() {
        List<Offer> result = new ArrayList<>();
        for (Offer offer : rebuildState().getOffers().values()) {
            if (!offer.isOpen()) {
                result.add(offer);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** @return toutes les transactions (tous statuts) */
    public List<Transaction> getAllTransactions() {
        return Collections.unmodifiableList(new ArrayList<>(rebuildState().getTransactions().values()));
    }

    /**
     * @param from début inclus
     * @param to   fin exclue
     * @return les transactions créées dans {@code [from, to[} (tous statuts)
     */
    public List<Transaction> getTransactionsBetween(Instant from, Instant to) {
        List<Transaction> result = new ArrayList<>();
        for (Transaction tx : rebuildState().getTransactions().values()) {
            if (inRange(tx.getCreatedAt(), from, to)) {
                result.add(tx);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** @return les lignes invalides détectées dans le journal */
    public List<JournalReadResult.InvalidLine> getInvalidLines() {
        return repository.readJournal().getInvalidLines();
    }

    /**
     * @param instant instant testé
     * @param from    début inclus ({@code null} = pas de borne)
     * @param to      fin exclue ({@code null} = pas de borne)
     * @return {@code true} si l'instant est dans l'intervalle
     */
    static boolean inRange(Instant instant, Instant from, Instant to) {
        return (from == null || !instant.isBefore(from)) && (to == null || instant.isBefore(to));
    }

    private List<MarketEvent> filter(Predicate<MarketEvent> predicate) {
        List<MarketEvent> result = new ArrayList<>();
        for (MarketEvent event : getFullHistory()) {
            if (predicate.test(event)) {
                result.add(event);
            }
        }
        return Collections.unmodifiableList(result);
    }
}
