package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.exception.MarketPersistenceException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.market.persistence.JournalReadResult;
import fr.ensta.agoraenergie.market.persistence.JsonMarketRepository;
import fr.ensta.agoraenergie.market.persistence.MarketRepository;

import java.nio.file.Path;
import java.util.Optional;

/** Dépôt réel dont on peut simuler la panne à partir d'un type d'événement donné. */
final class FailingRepository implements MarketRepository {

    private final JsonMarketRepository delegate;
    private MarketEventType failFrom;
    private boolean down;

    FailingRepository(Path directory) {
        this.delegate = new JsonMarketRepository(directory, false);
    }

    /** Le disque tombe en panne lors de l'écriture de ce type d'événement, et le reste. */
    void failFrom(MarketEventType type) {
        this.failFrom = type;
    }

    void repair() {
        failFrom = null;
        down = false;
    }

    @Override
    public MarketEvent append(MarketEvent event) {
        if (down || event.getType() == failFrom) {
            down = true;
            throw new MarketPersistenceException("disque plein (simulation)");
        }
        return delegate.append(event);
    }

    @Override
    public void initialize() {
        delegate.initialize();
    }

    @Override
    public JournalReadResult readJournal() {
        return delegate.readJournal();
    }

    @Override
    public Optional<MarketConfiguration> loadConfiguration() {
        return delegate.loadConfiguration();
    }

    @Override
    public void saveConfiguration(MarketConfiguration configuration) {
        delegate.saveConfiguration(configuration);
    }

    @Override
    public String getLocation() {
        return delegate.getLocation();
    }
}
