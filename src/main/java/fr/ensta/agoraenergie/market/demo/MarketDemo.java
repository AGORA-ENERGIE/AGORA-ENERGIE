package fr.ensta.agoraenergie.market.demo;

import fr.ensta.agoraenergie.integration.adapters.InMemoryContractValidator;
import fr.ensta.agoraenergie.integration.adapters.InMemoryEnergyAvailabilityProvider;
import fr.ensta.agoraenergie.integration.adapters.InMemoryMarketParticipant;
import fr.ensta.agoraenergie.integration.adapters.SimpleGridCapacityProvider;
import fr.ensta.agoraenergie.market.dto.MarketHistoryDTO;
import fr.ensta.agoraenergie.market.dto.OfferDTO;
import fr.ensta.agoraenergie.market.dto.TransactionDTO;
import fr.ensta.agoraenergie.market.exception.MarketException;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.ports.MarketEventListener;
import fr.ensta.agoraenergie.market.pricing.DynamicPricing;
import fr.ensta.agoraenergie.market.service.MarketService;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Démonstration console autonome du module Energy Market (n'utilise que {@link MarketService},
 * comme le fera l'interface JavaFX). Ne remplace pas les tests unitaires et ne modifie pas le
 * point d'entrée JavaFX de l'application.
 * <p>
 * Exécution (depuis la racine du projet, après {@code ./mvnw compile}) :
 * <pre>
 * java -cp target/classes fr.ensta.agoraenergie.market.demo.MarketDemo [repertoire]
 * </pre>
 * Le répertoire par défaut est {@code data/market-demo}, afin de ne pas mélanger les données de
 * démonstration avec l'historique réel ({@code data/market}). Relancer la démonstration montre la
 * reconstruction de l'état à partir du journal existant.
 */
public final class MarketDemo {

    private MarketDemo() {
    }

    /**
     * @param args argument optionnel : répertoire de stockage
     * @throws MarketException si une opération de démonstration est refusée
     */
    public static void main(String[] args) throws MarketException {
        Path dir = args.length > 0 ? Paths.get(args[0]) : Paths.get("data", "market-demo");
        System.out.println("=== AGORA-ENERGIE - Démonstration du marché P2P ===");
        System.out.println("Stockage : " + dir.toAbsolutePath());

        // 1-2. Initialisation et chargement des données persistantes
        InMemoryEnergyAvailabilityProvider energy = new InMemoryEnergyAvailabilityProvider();
        MarketService market = newService(dir, energy);
        market.start();
        System.out.println("Marché démarré, stratégie : " + market.getPricingStrategyDescription());
        System.out.println("Offres restaurées depuis le journal : " + market.getAllOffers().size()
                + " (dont ouvertes : " + market.getActiveOffers().size() + ")");

        market.addListener(new MarketEventListener() {
            @Override
            public void onTransactionExecuted(TransactionDTO transaction) {
                System.out.println("  [événement] transaction exécutée : " + transaction);
            }

            @Override
            public void onTransactionRejected(TransactionDTO transaction, String reason) {
                System.out.println("  [événement] transaction refusée : " + reason);
            }
        });

        // 3. Participants de démonstration
        registerDemoParticipants(market, energy);

        // 4. Offres
        OfferDTO s1 = market.createSellOffer("demo-alice", new BigDecimal("6"), new BigDecimal("0.15"));
        OfferDTO s2 = market.createSellOffer("demo-bob", new BigDecimal("4"), new BigDecimal("0.18"));
        OfferDTO b1 = market.createBuyOffer("demo-carol", new BigDecimal("8"), new BigDecimal("0.22"));
        OfferDTO b2 = market.createBuyOffer("demo-dave", new BigDecimal("3"), new BigDecimal("0.16"));
        System.out.println("\nOffres créées :");
        for (OfferDTO o : new OfferDTO[]{s1, s2, b1, b2}) {
            System.out.println("  " + o);
        }
        try {
            market.createBuyOffer("demo-carol", new BigDecimal("-1"), new BigDecimal("0.20"));
        } catch (MarketException e) {
            System.out.println("  Offre invalide refusée (" + e.getErrorCode() + ") : " + e.getMessage());
        }

        // 5-6. Appariement et transactions
        System.out.println("\nAppariement (enchère k=0.5) :");
        List<TransactionDTO> trades = market.runMatching();
        System.out.println("  " + trades.size() + " transaction(s) produite(s)");

        market.setPricingStrategy(new DynamicPricing(new BigDecimal("0.18"), new BigDecimal("0.5"),
                new BigDecimal("0.10"), new BigDecimal("0.30")));
        market.createSellOffer("demo-bob", new BigDecimal("2"), new BigDecimal("0.14"));
        System.out.println("\nAppariement (stratégie dynamique) :");
        market.runMatching();

        System.out.println("\nOffres ouvertes restantes :");
        for (OfferDTO o : market.getActiveOffers()) {
            System.out.println("  " + o);
        }

        // 7. Statistiques
        System.out.println("\n" + market.getStatistics());

        // 8. Historique
        System.out.println("\nHistorique de l'offre " + b1.getId() + " :");
        for (MarketHistoryDTO h : market.getOfferHistory(b1.getId())) {
            System.out.println("  " + h.getSummary());
        }
        System.out.println("Événements TRANSACTION_EXECUTED : "
                + market.getHistoryByType(MarketEventType.TRANSACTION_EXECUTED).size());
        System.out.println("Taille totale du journal : " + market.getFullHistory().size() + " événements");
        market.stop();

        // 9. Vérification de la persistance après redémarrage
        MarketService restarted = newService(dir, new InMemoryEnergyAvailabilityProvider());
        restarted.start();
        System.out.println("\nAprès redémarrage : " + restarted.getAllOffers().size() + " offres, "
                + restarted.getTransactions().size() + " transactions, stratégie "
                + restarted.getPricingStrategyDescription());
        System.out.println("Offre " + b1.getId() + " : " + restarted.getOffer(b1.getId()).orElse(null));
        restarted.stop();
        System.out.println("=== Fin de la démonstration ===");
    }

    private static MarketService newService(Path dir, InMemoryEnergyAvailabilityProvider energy) {
        return MarketService.builder()
                .dataDirectory(dir)
                .energyProvider(energy)
                .gridProvider(SimpleGridCapacityProvider.unlimited())
                .contractValidator(InMemoryContractValidator.permissive())
                .build();
    }

    private static void registerDemoParticipants(MarketService market, InMemoryEnergyAvailabilityProvider energy) {
        market.registerParticipant(new InMemoryMarketParticipant("demo-alice", "Alice (solaire)", new BigDecimal("10")));
        market.registerParticipant(new InMemoryMarketParticipant("demo-bob", "Bob (éolien)", new BigDecimal("10")));
        market.registerParticipant(new InMemoryMarketParticipant("demo-carol", "Carol (consommatrice)", new BigDecimal("50")));
        market.registerParticipant(new InMemoryMarketParticipant("demo-dave", "Dave (consommateur)", new BigDecimal("20")));
        energy.setAvailableEnergy("demo-alice", new BigDecimal("20"));
        energy.setAvailableEnergy("demo-bob", new BigDecimal("20"));
    }
}
