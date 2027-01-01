# Brancher une interface JavaFX

L'interface n'utilise que `MarketService`, les DTO et `MarketEventListener`. Aucune classe du marché ne dépend
de JavaFX.

## Trois règles

1. **Opérations du marché dans un `Task`** : elles écrivent sur le disque, et les lectures peuvent attendre la fin
   d'un appariement.
2. **Composants graphiques modifiés sur le thread JavaFX** : les notifications arrivent sur un autre thread,
   donc passer par `Platform.runLater`.
3. **Jamais d'attente dans un observateur** : il est appelé pendant que le marché est verrouillé.

## Initialisation

Créer **un seul** `MarketService` dans la classe `Application`, puis le transmettre aux contrôleurs :

```java
// Application.start(...)
market.start();
controller.init(market);

// Application.stop()
controller.close();
market.stop();
```

La construction de `market` est décrite dans [INTEGRATION.md](INTEGRATION.md#assemblage).

## Contrôleur complet

```java
package fr.ensta.agoraenergie;

import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.MarketStatisticsDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.exception.MarketException;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.service.MarketService;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class MarketController implements MarketEventListener {

    @FXML private TableView<OfferDTO> offers;
    @FXML private TableColumn<OfferDTO, String> offerParticipant;
    @FXML private TableColumn<OfferDTO, BigDecimal> offerRemaining;
    @FXML private TableColumn<OfferDTO, BigDecimal> offerPrice;
    @FXML private TableView<TransactionDTO> transactions;
    @FXML private TableColumn<TransactionDTO, String> transactionStatus;
    @FXML private TableColumn<TransactionDTO, BigDecimal> transactionAmount;
    @FXML private ListView<String> history;
    @FXML private Label statistics;
    @FXML private TextField participant;
    @FXML private TextField quantity;
    @FXML private TextField price;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "marche");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean refreshPlanned = new AtomicBoolean();
    private MarketService market;

    @FXML
    private void initialize() {
        offerParticipant.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().getParticipantId()));
        offerRemaining.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getRemainingQuantity()));
        offerPrice.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getLimitPrice()));
        transactionStatus.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().getStatus().name()));
        transactionAmount.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().getTotalAmount()));
    }

    public void init(MarketService service) {
        market = service;
        market.addListener(this);
        refresh();
    }

    public void close() {
        market.removeListener(this);
        worker.shutdown();
    }

    // ------------------------------------------------------------- boutons

    @FXML
    private void onSell() {
        String id = participant.getText();
        BigDecimal kwh;
        BigDecimal limit;
        try {
            kwh = new BigDecimal(quantity.getText().trim());
            limit = new BigDecimal(price.getText().trim());
        } catch (NumberFormatException e) {
            showError("Quantité ou prix invalide");
            return;
        }
        run(() -> market.createSellOffer(id, kwh, limit), offer -> quantity.clear());
    }

    @FXML
    private void onMatch() {
        run(market::runMatching, trades -> { });
    }

    // ------------------------------------------------------- notifications

    /** Appelée pour chaque événement du marché, hors du thread JavaFX. */
    @Override
    public void onMarketEvent(MarketHistoryDTO event) {
        refresh();
    }

    // ------------------------------------------------------ rafraîchissement

    /** Regroupe les demandes : une rafale d'événements ne provoque qu'un rafraîchissement. */
    private void refresh() {
        if (!refreshPlanned.compareAndSet(false, true)) {
            return;
        }
        Platform.runLater(() -> run(() -> {
            refreshPlanned.set(false);
            return new Snapshot(market);
        }, this::display));
    }

    private void display(Snapshot snapshot) {
        offers.getItems().setAll(snapshot.offers);
        transactions.getItems().setAll(snapshot.transactions);
        history.getItems().clear();
        for (MarketHistoryDTO event : snapshot.history) {
            history.getItems().add(event.getSummary());
        }
        statistics.setText(snapshot.statistics.getExecutedTransactions() + " échanges, "
                + snapshot.statistics.getTradedEnergy() + " kWh");
    }

    /** Données lues hors du thread JavaFX. */
    private static final class Snapshot {
        private final List<OfferDTO> offers;
        private final List<TransactionDTO> transactions;
        private final List<MarketHistoryDTO> history;
        private final MarketStatisticsDTO statistics;

        private Snapshot(MarketService market) {
            offers = market.getActiveOffers();
            transactions = market.getTransactions();
            history = market.getFullHistory();
            statistics = market.getStatistics();
        }
    }

    // --------------------------------------------------- tâches et erreurs

    private <T> void run(Callable<T> operation, Consumer<T> onSuccess) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return operation.call();
            }
        };
        task.setOnSucceeded(e -> onSuccess.accept(task.getValue()));
        task.setOnFailed(e -> showError(describe(task.getException())));
        worker.execute(task);
    }

    private static String describe(Throwable error) {
        if (error instanceof InsufficientBalanceException) {
            InsufficientBalanceException e = (InsufficientBalanceException) error;
            return "Il manque " + e.getRequiredAmount().subtract(e.getAvailableBalance()) + " EUR";
        }
        if (error instanceof MarketException) {
            return error.getMessage();                       // erreur métier, message lisible
        }
        return "Erreur technique : " + error.getMessage();   // fichier inaccessible, marché arrêté...
    }

    private static void showError(String message) {
        new Alert(Alert.AlertType.ERROR, message).show();
    }
}
```

Dans le fichier FXML, chaque `fx:id` porte le nom du champ, et les boutons utilisent `onAction="#onSell"` et
`onAction="#onMatch"`.

## Données utiles à l'affichage

| Besoin | Méthode |
|---|---|
| Achats et ventes séparés | `getBuyOffers()`, `getSellOffers()` |
| Taux d'exécution d'une offre | `OfferDTO.getFillRatePercent()` |
| Motif d'un refus | `TransactionDTO.getStatusReason()` |
| Explication du prix | `TransactionDTO.getPricingDetails()` |
| Détail d'une offre | `getOfferHistory(id)` |
| Graphique des prix | `getTransactionsBetween(debut, fin)` |
