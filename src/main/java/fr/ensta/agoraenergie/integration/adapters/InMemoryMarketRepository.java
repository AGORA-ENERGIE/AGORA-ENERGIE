package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.persistence.JournalReadResult;
import fr.ensta.agoraenergie.market.persistence.MarketRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Thread-safe in-memory implementation of {@link MarketRepository} suitable for
 * interactive CLI sessions, simulations, and isolated unit tests without writing files to disk.
 */
public final class InMemoryMarketRepository implements MarketRepository {

    /** In-memory append-only journal of market events. */
    private final List<MarketEvent> events = new ArrayList<>();

    /** Stored market configuration snapshot. */
    private MarketConfiguration configuration;

    /** Next monotonic event sequence number. */
    private long nextSequence = 1L;

    @Override
    public synchronized void initialize() {
        // Nothing to allocate on disk for an in-memory repository.
    }

    @Override
    public synchronized MarketEvent append(MarketEvent event) {
        Objects.requireNonNull(event, "MarketEvent must not be null.");
        MarketEvent numbered = event.withSequence(nextSequence++);
        events.add(numbered);
        return numbered;
    }

    @Override
    public synchronized JournalReadResult readJournal() {
        return new JournalReadResult(events, Collections.emptyList());
    }

    @Override
    public synchronized Optional<MarketConfiguration> loadConfiguration() {
        return Optional.ofNullable(configuration);
    }

    @Override
    public synchronized void saveConfiguration(MarketConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "MarketConfiguration must not be null.");
    }

    @Override
    public String getLocation() {
        return "in-memory";
    }
}
