package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.integration.adapters.InMemoryContractValidator;
import fr.ensta.agoraenergie.integration.adapters.InMemoryEnergyAvailabilityProvider;
import fr.ensta.agoraenergie.integration.adapters.InMemoryMarketParticipant;
import fr.ensta.agoraenergie.integration.adapters.SimpleGridCapacityProvider;
import fr.ensta.agoraenergie.market.persistence.JsonMarketRepository;
import fr.ensta.agoraenergie.market.ports.EnergyAvailabilityProvider;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Environnement de test complet du marché, avec des implémentations en mémoire des ports.
 */
public final class MarketTestFixture {

    /** Instant de départ des tests. */
    public static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    public final Path directory;
    public final MutableClock clock = new MutableClock(T0);
    public final InMemoryEnergyAvailabilityProvider energy = new InMemoryEnergyAvailabilityProvider();
    public final SimpleGridCapacityProvider grid = SimpleGridCapacityProvider.unlimited();
    public final InMemoryContractValidator contracts = InMemoryContractValidator.permissive();
    public final Map<String, InMemoryMarketParticipant> participants = new LinkedHashMap<>();
    public JsonMarketRepository repository;
    public EnergyMarket market;
    private EnergyAvailabilityProvider energyPort = energy;

    /**
     * @param directory répertoire temporaire de stockage
     */
    public MarketTestFixture(Path directory) {
        this.directory = directory;
        this.repository = new JsonMarketRepository(directory, false);
        this.market = newMarket(repository);
    }

    /**
     * Remplace le port énergie (ex. implémentation défaillante) et recrée le marché.
     *
     * @param port port à utiliser
     * @return cette fixture
     */
    public MarketTestFixture withEnergyPort(EnergyAvailabilityProvider port) {
        this.energyPort = port;
        this.market = newMarket(repository);
        return this;
    }

    private EnergyMarket newMarket(JsonMarketRepository repo) {
        return new EnergyMarket(repo, energyPort, grid, contracts, clock);
    }

    /** @return le marché démarré */
    public EnergyMarket start() {
        market.start();
        return market;
    }

    /**
     * Crée et enregistre un participant.
     *
     * @param id      identifiant
     * @param balance solde (EUR)
     * @param kwh     énergie disponible (kWh)
     * @return le participant
     */
    public InMemoryMarketParticipant participant(String id, String balance, String kwh) {
        InMemoryMarketParticipant p = new InMemoryMarketParticipant(id, id, new BigDecimal(balance));
        participants.put(id, p);
        market.registerParticipant(p);
        energy.setAvailableEnergy(id, new BigDecimal(kwh));
        return p;
    }

    /**
     * Simule un redémarrage : nouveau dépôt et nouveau marché sur le même répertoire,
     * ré-enregistrement des participants, démarrage.
     *
     * @return le nouveau marché démarré
     */
    public EnergyMarket restart() {
        market.stop();
        repository = new JsonMarketRepository(directory, false);
        market = newMarket(repository);
        for (InMemoryMarketParticipant p : participants.values()) {
            market.registerParticipant(p);
        }
        market.start();
        return market;
    }

    /**
     * @param value texte
     * @return le décimal
     */
    public static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
