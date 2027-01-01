package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.persistence.MarketRepository;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Publie les événements du marché : écriture dans le journal (d'abord) puis notification des
 * observateurs. Une erreur d'écriture remonte à l'appelant ; une erreur d'un observateur est
 * journalisée via {@link System.Logger} et n'interrompt pas le marché.
 * <p>
 * Un événement décrivant un fait <em>déjà réalisé</em> (paiement effectué) ne peut pas être refusé :
 * {@link #publishCommitted} le met en attente si le journal est indisponible. Les événements en attente
 * sont réécrits, dans l'ordre, avant tout nouvel événement : tant que le journal reste indisponible,
 * {@link #publish} échoue et aucune nouvelle opération n'est acceptée.
 */
public final class MarketEventPublisher {

    private static final System.Logger LOGGER = System.getLogger(MarketEventPublisher.class.getName());

    private final MarketRepository repository;
    private final List<MarketEventListener> listeners = new CopyOnWriteArrayList<>();
    private final Deque<MarketEvent> pendingEvents = new ArrayDeque<>();

    /**
     * @param repository dépôt où écrire les événements
     */
    public MarketEventPublisher(MarketRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * Écrit l'événement dans le journal puis notifie {@link MarketEventListener#onMarketEvent}.
     * Les éventuels événements en attente sont écrits d'abord.
     *
     * @param event événement
     * @return l'événement enregistré (avec numéro de séquence)
     * @throws fr.ensta.agoraenergie.market.exception.MarketPersistenceException en cas d'échec d'écriture
     */
    public synchronized MarketEvent publish(MarketEvent event) {
        while (!pendingEvents.isEmpty()) {
            write(pendingEvents.peek());
            pendingEvents.remove();
        }
        return write(event);
    }

    /**
     * Publie un événement décrivant un fait déjà réalisé. Ne lève jamais d'erreur d'écriture :
     * en cas d'échec, l'événement est conservé et réécrit avant la prochaine publication.
     *
     * @param event événement
     * @return {@code true} si l'événement est écrit, {@code false} s'il est en attente
     */
    public synchronized boolean publishCommitted(MarketEvent event) {
        try {
            publish(event);
            return true;
        } catch (RuntimeException e) {
            pendingEvents.add(event);
            LOGGER.log(System.Logger.Level.ERROR, "Journal indisponible, événement mis en attente : " + event, e);
            return false;
        }
    }

    /** @return le nombre d'événements en attente d'écriture */
    public synchronized int getPendingEventCount() {
        return pendingEvents.size();
    }

    private MarketEvent write(MarketEvent event) {
        MarketEvent stored = repository.append(event);
        final MarketHistoryDTO dto = MarketHistoryDTO.from(stored);
        notifyListeners(l -> l.onMarketEvent(dto));
        return stored;
    }

    /**
     * Applique une notification typée à chaque observateur, en isolant leurs erreurs.
     *
     * @param action notification à émettre
     */
    public void notifyListeners(Consumer<MarketEventListener> action) {
        for (MarketEventListener listener : listeners) {
            try {
                action.accept(listener);
            } catch (RuntimeException e) {
                LOGGER.log(System.Logger.Level.WARNING, "Observateur du marché en erreur : " + listener, e);
            }
        }
    }

    /**
     * @param listener observateur à ajouter
     */
    public void addListener(MarketEventListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    /**
     * @param listener observateur à retirer
     * @return {@code true} s'il était enregistré
     */
    public boolean removeListener(MarketEventListener listener) {
        return listeners.remove(listener);
    }
}
