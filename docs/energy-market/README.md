# Module Energy Market

Marché local pair-à-pair d'AGORA-ÉNERGIE : offres, carnet d'ordres, appariement, tarification,
transactions et historique complet, sans base de données.

- Connecter les modules Membres, Contrats, Réseau et Équipements : [INTEGRATION.md](INTEGRATION.md)
- Brancher une interface JavaFX : [JAVAFX.md](JAVAFX.md)

## 1. Démarrage rapide

```java
InMemoryEnergyAvailabilityProvider energy = new InMemoryEnergyAvailabilityProvider();
MarketService market = MarketService.builder()
        .dataDirectory(Paths.get("data", "market"))
        .energyProvider(energy)
        .gridProvider(SimpleGridCapacityProvider.unlimited())
        .contractValidator(InMemoryContractValidator.permissive())
        .build();
market.start();                                   // crée les fichiers ou recharge l'historique

market.registerParticipant(new InMemoryMarketParticipant("alice", "Alice", new BigDecimal("10")));
market.registerParticipant(new InMemoryMarketParticipant("bob", "Bob", new BigDecimal("50")));
energy.setAvailableEnergy("alice", new BigDecimal("20"));

OfferDTO sale = market.createSellOffer("alice", new BigDecimal("6"), new BigDecimal("0.15"));
market.createBuyOffer("bob", new BigDecimal("4"), new BigDecimal("0.21"));

List<TransactionDTO> trades = market.runMatching();        // 4 kWh à 0,18 EUR/kWh
List<MarketHistoryDTO> history = market.getOfferHistory(sale.getId());
market.stop();
```

| Action | Commande |
|---|---|
| Tests | `./mvnw test` (ou clic droit sur `src/test/java` dans IntelliJ) |
| Démonstration | `./mvnw compile` puis `java -cp target/classes fr.ensta.agoraenergie.market.demo.MarketDemo` |

La démonstration écrit dans `data/market-demo`, jamais dans l'historique réel `data/market`.

## 2. Architecture

Architecture « ports et adaptateurs » : le cœur ne connaît que des interfaces.

```text
 CLI / JavaFX ──▶ MarketService (façade, DTO)
                        │
                  EnergyMarket (coordination, verrou)
        ┌───────────┬───┴────────┬──────────────────┐
   OrderBook  MatchingEngine  TransactionExecutor  MarketEventPublisher
                    │            │        │              │
            PricingStrategy      │   MarketValidator     ▼
                                 ▼                 MarketRepository
        ports : MarketParticipant, EnergyAvailabilityProvider,   (JSONL)
                GridCapacityProvider, ContractValidator
```

| Paquetage (`fr.ensta.agoraenergie…`) | Contenu |
|---|---|
| `market.service` | `MarketService`, seul point d'entrée à utiliser depuis l'extérieur |
| `market.dto` | Objets immuables pour l'affichage |
| `market.core` | Logique métier |
| `market.model` | Offres, transactions, événements, configuration |
| `market.pricing` | Stratégies tarifaires |
| `market.ports` | Interfaces à implémenter par l'équipe |
| `market.persistence` | Journal, configuration, reconstruction, consultation |
| `market.exception` | Exceptions métier |
| `market.demo` | Démonstration console |
| `integration.adapters` | Implémentations en mémoire (tests, démonstration) |

### Rôle des classes

| Classe | Rôle |
|---|---|
| `EnergyMarket` | Coordonne les opérations, sous un verrou unique |
| `OrderBook` | Trie les offres ouvertes |
| `MatchingEngine` / `Match` | Cherche la prochaine paire compatible, sans rien modifier |
| `MarketValidator` | Regroupe toutes les règles de validation |
| `TransactionExecutor` / `ExecutionResult` | Réserve, paie, livre, compense en cas d'échec |
| `ParticipantRegistry` | Participants enregistrés |
| `MarketEventPublisher` | Écrit dans le journal, puis prévient les observateurs |
| `MarketStatisticsCalculator` | Calcule les statistiques |
| `Offer`, `Transaction` | Données et transitions autorisées |
| `OfferType`, `OfferStatus`, `TransactionStatus`, `MarketEventType` | Énumérations |
| `MarketContext` | Photo du carnet transmise aux stratégies |
| `MarketEvent`, `MarketEvents` | Événement du journal et sa fabrique |
| `MarketConfiguration` | Réglages immuables |
| `PricingStrategies`, `PriceQuote` | Fabrique de stratégies, prix calculé et justifié |
| `MarketRepository`, `JsonMarketRepository`, `JsonCodec` | Port de persistance, implémentation fichiers, codec JSON |
| `MarketStateReconstructor`, `MarketState`, `JournalReadResult` | Relecture du journal |
| `MarketHistoryService` | Consultation en lecture seule |

## 3. Carnet d'ordres

Il contient les offres `ACTIVE` et `PARTIALLY_FILLED`.

- Ventes : prix croissant. Achats : prix décroissant.
- À prix égal : la plus ancienne d'abord (FIFO).
- Une exécution partielle ne change pas la priorité de l'offre.
- Une offre retirée du carnet reste consultable (`getAllOffers`, `getClosedOffers`).

## 4. Appariement

`runMatching()` expire d'abord les offres périmées, puis répète jusqu'à épuisement :

1. prendre l'achat le plus prioritaire ;
2. parcourir les ventes par priorité, et s'arrêter dès que `prix vendeur > prix acheteur` ;
3. ignorer les offres du même participant et les paires ayant déjà échoué dans ce cycle ;
4. demander un prix à la stratégie ; si elle n'en propose pas, passer à la vente suivante ;
5. exécuter pour `min(quantité restante achat, quantité restante vente)`.

L'appariement est manuel par défaut. Pour le déclencher à chaque offre :
`market.updateConfiguration(market.getConfiguration().withAutoMatchOnSubmit(true))`.

## 5. Stratégies tarifaires

`Pv` = prix minimum du vendeur, `Pa` = prix maximum de l'acheteur.
Le prix final respecte toujours `Pv ≤ p ≤ Pa`.

| Stratégie | Formule | Hypothèse |
|---|---|---|
| `FixedPricing` | `p = prix communautaire` ; pas d'échange s'il sort des limites | Tarif unique et stable |
| `AuctionPricing` (défaut, `k = 0,5`) | `p = Pv + k × (Pa − Pv)` | Le gain est partagé entre les deux parties |
| `DynamicPricing` | `p = Pref × (1 + α × I)`, avec `I = (D − S) / (D + S)`, borné par `[Pmin, Pmax]` et `[Pv, Pa]` | La rareté fait monter le prix |

`D` et `S` sont la demande et l'offre restantes dans le carnet (kWh).

```java
market.setPricingStrategy(new FixedPricing(new BigDecimal("0.18")));
```

**Stratégie personnalisée** : implémenter `PricingStrategy`, puis la déclarer **avant** `start()`, à chaque
lancement. Sans cette déclaration, `setPricingStrategy` la refuse, car elle ne pourrait pas être restaurée.

```java
PricingStrategies.register("MA_STRATEGIE", parametres -> new MaStrategie(parametres));
```

## 6. Cycle de vie d'une offre

```text
ACTIVE ──▶ PARTIALLY_FILLED ──▶ FILLED
   │              │
   └──────┬───────┘
          └──▶ CANCELLED ou EXPIRED
```

Règles de saisie : quantité > 0 (3 décimales au plus, soit 1 Wh), prix > 0 (4 décimales au plus,
5 EUR/kWh maximum par défaut), expiration dans le futur (24 h par défaut).

Une offre n'est pas modifiable : on l'annule puis on en crée une autre.

## 7. Cycle de vie d'une transaction

```text
PROPOSED ──▶ ACCEPTED ──▶ EXECUTED
    │            │
    └─────┬──────┘
          └──▶ CANCELLED ou REJECTED_NETWORK
```

1. Validation des offres, des contrats et du solde.
2. Réservation de l'énergie, puis écriture de `ACCEPTED` dans le journal.
3. Validation du réseau.
4. Débit de l'acheteur, crédit du vendeur, consommation de l'énergie réservée.
5. Mise à jour des offres et écriture de `EXECUTED`.

Un échec aux étapes 1 à 4 libère la réservation et rembourse l'acheteur. Après l'étape 4, l'échange est
définitif : une panne ultérieure ne peut ni l'annuler ni le répéter. Une transaction déjà traitée est refusée
si on tente de l'exécuter à nouveau.

## 8. Persistance

```text
data/market/
├── market-history.jsonl     journal intégral, un événement JSON par ligne
├── market-config.json       configuration courante
└── market-config.json.bak   configuration précédente
```

Le répertoire se choisit avec `dataDirectory(...)` ou `-Dagora.market.dataDir=...`.
Il n'est pas versionné par Git.

Exemple d'événement (mis en forme ici, sur une seule ligne dans le fichier) :

```json
{"id": "EVT-…", "sequence": 12, "type": "OFFER_PARTIALLY_FILLED", "category": "OFFER",
 "timestamp": "2026-12-31T01:30:50Z", "offerId": "OFF-…", "transactionId": "TX-…",
 "participantId": "alice", "outcome": "SUCCESS", "reason": null,
 "data": {"remainingQuantity": "2.000", "offerStatus": "PARTIALLY_FILLED"}}
```

Le journal est en ajout seul : aucune ligne n'est modifiée ni supprimée. Chaque événement contient l'état
complet de l'offre ou de la transaction, donc relire le journal suffit à reconstruire le marché.

| Incident | Comportement |
|---|---|
| Ligne illisible ou tronquée | Ignorée, conservée dans le fichier, signalée par `JOURNAL_RECOVERY` |
| Configuration corrompue | La copie `.bak` est utilisée |
| Disque en panne avant le paiement | L'opération échoue, rien n'est débité |
| Disque en panne après le paiement | Les événements attendent en mémoire ; le marché refuse toute nouvelle opération jusqu'à leur écriture |
| Arrêt brutal, transaction `PROPOSED` | Annulée au redémarrage, offres toujours actives |
| Arrêt brutal, transaction `ACCEPTED` | Le paiement est incertain : la transaction **et ses deux offres** sont annulées. Vérifier les soldes, puis recréer les offres si besoin |
| Arrêt brutal entre la transaction et ses offres | Les quantités sont recalculées et l'historique complété |

## 9. Consulter l'historique

```java
market.getFullHistory();
market.getHistoryByType(MarketEventType.OFFER_CANCELLED, MarketEventType.OFFER_EXPIRED);
market.getOfferHistory(offerId);
market.getTransactionHistory(transactionId);
market.getParticipantHistory("alice");
market.getTransactionsBetween(debut, fin);   // début inclus, fin exclue
market.getClosedOffers();                    // offres exécutées, annulées ou expirées
```

Aucune de ces méthodes ne modifie les données.

## 10. Erreurs

| Exception | Cause |
|---|---|
| `InvalidOfferException` | Paramètre invalide, participant inconnu, offre introuvable ou déjà close |
| `InsufficientBalanceException` | Solde insuffisant |
| `InsufficientEnergyException` | Énergie insuffisante |
| `ExpiredContractException` | Contrat absent ou expiré |
| `GridCapacityException` | Réseau saturé ou liaison interdite |
| `MarketPersistenceException` (non vérifiée) | Fichier inaccessible |
| `IllegalStateException` | Marché non démarré |

Les cinq premières héritent de `MarketException`. Pendant un appariement, elles ne sont pas levées : la
transaction passe à `CANCELLED` ou `REJECTED_NETWORK`, avec son motif. Une panne technique d'un module
connecté interrompt le cycle et remonte à l'appelant.

## 11. Choix et hypothèses

- **Soldes et stocks d'énergie non sauvegardés** : ils appartiennent aux modules Membres et Équipements.
- **Ressources vérifiées à la soumission, mais non bloquées** : un participant peut publier plusieurs offres
  dépassant ensemble ses moyens. Le contrôle définitif a lieu à l'exécution.
- **Pertes réseau informatives** : l'acheteur paie la quantité injectée par le vendeur.
- **Montants arrondis au centime** : un micro-échange valant moins d'un demi-centime est gratuit.
- **Un seul processus** à la fois par répertoire de données.
- **Codec JSON interne** : évite d'ajouter une dépendance au projet.
- **Classes et méthodes de test publiques** : IntelliJ exécute les tests dans le module Java nommé, où JUnit
  n'accède qu'aux éléments publics des paquetages exportés. Garder cette règle pour tout nouveau test.
