package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.exception.MarketPersistenceException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class JsonMarketRepositoryTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @TempDir
    public Path dir;

    private JsonMarketRepository repository() {
        return new JsonMarketRepository(dir.resolve("a/b"), false);
    }

    private static MarketEvent event(String info) {
        return MarketEvent.builder(MarketEventType.MARKET_STARTED, T0).outcome(MarketEvent.Outcome.SUCCESS)
                .reason("motif \"é\"\n").put("info", info).build();
    }

    private static void write(Path file, String content) throws IOException {
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void createsDirectoriesAndFiles() {
        JsonMarketRepository repository = repository();
        repository.initialize();
        repository.initialize(); // idempotent
        assertTrue(Files.exists(repository.getHistoryFile()));
        assertEquals(repository.getDirectory().toString(), repository.getLocation());
        assertTrue(repository.readJournal().getEvents().isEmpty());
        assertFalse(repository.loadConfiguration().isPresent());
    }

    @Test
    public void appendsWithoutRewritingAndReadsBack() throws IOException {
        JsonMarketRepository repository = new JsonMarketRepository(dir); // avec synchronisation disque
        repository.initialize();
        repository.append(event("un"));
        String first = new String(Files.readAllBytes(repository.getHistoryFile()), StandardCharsets.UTF_8);
        assertEquals(2, repository.append(event("deux")).getSequence());
        String both = new String(Files.readAllBytes(repository.getHistoryFile()), StandardCharsets.UTF_8);
        assertTrue(both.startsWith(first));
        assertEquals(2, both.split("\n").length);

        MarketEvent read = repository.reload().getEvents().get(0);
        assertEquals("un", read.getData().get("info"));
        assertEquals("motif \"é\"\n", read.getReason().get());
        assertEquals(T0, read.getTimestamp());
        assertEquals(MarketEvent.Outcome.SUCCESS, read.getOutcome());
    }

    @Test
    public void isolatesInvalidAndTruncatedLines() throws IOException {
        JsonMarketRepository repository = repository();
        repository.initialize();
        repository.append(event("un"));
        Path file = repository.getHistoryFile();
        String garbage = "pas du json\r\n\n{\"type\":\"INCONNU\",\"timestamp\":\"" + T0 + "\",\"id\":\"x\"}\n"
                + "{\"timestamp\":\"" + T0 + "\"}\n"
                + "{\"id\":\"y\",\"type\":\"MARKET_STOPPED\",\"timestamp\":\"" + T0 + "\",\"data\":3}\n"
                + "{\"id\":\"" + String.join("", java.util.Collections.nCopies(300, "z"));
        Files.write(file, garbage.getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);

        JsonMarketRepository reopened = repository();
        reopened.initialize();
        List<JournalReadResult.InvalidLine> invalid = reopened.readJournal().getInvalidLines();
        assertEquals(5, invalid.size());
        assertFalse(reopened.readJournal().isClean());
        assertEquals(2, invalid.get(0).getLineNumber());
        assertEquals("pas du json", invalid.get(0).getContent());
        assertFalse(invalid.get(0).isTruncated());
        assertTrue(invalid.get(4).isTruncated());
        assertTrue(invalid.get(4).getContent().endsWith("..."));
        assertTrue(invalid.get(4).toString().contains("tronquée"));
        assertFalse(invalid.get(4).getError().isEmpty());

        // le prochain ajout n'est pas collé à la ligne tronquée
        reopened.append(event("deux"));
        JournalReadResult result = reopened.reload();
        assertEquals(2, result.getEvents().size());
        assertEquals("deux", result.getEvents().get(1).getData().get("info"));
        assertEquals(5, result.getInvalidLines().size());
    }

    @Test
    public void readsMinimalEventsAndRenumbersDuplicates() throws IOException {
        JsonMarketRepository repository = repository();
        Files.createDirectories(repository.getDirectory());
        String line = "{\"id\":\"%s\",\"sequence\":1,\"type\":\"MARKET_STOPPED\",\"timestamp\":\"" + T0 + "\"}\n";
        write(repository.getHistoryFile(), String.format(line, "a") + String.format(line, "b"));
        List<MarketEvent> events = repository.readJournal().getEvents();
        assertEquals(2, events.get(1).getSequence());
        assertEquals(MarketEvent.Outcome.INFO, events.get(0).getOutcome());
    }

    @Test
    public void reportsStorageErrors() throws IOException {
        Path file = dir.resolve("fichier");
        write(file, "x");
        JsonMarketRepository notADirectory = new JsonMarketRepository(file, false);
        assertThrows(MarketPersistenceException.class, notADirectory::initialize);
        assertThrows(MarketPersistenceException.class, () -> notADirectory.append(event("x")));
        assertThrows(MarketPersistenceException.class,
                () -> notADirectory.saveConfiguration(MarketConfiguration.defaults()));

        JsonMarketRepository unreadable = repository();
        Files.createDirectories(unreadable.getHistoryFile()); // un répertoire à la place du journal
        assertThrows(MarketPersistenceException.class, unreadable::initialize);
    }

    @Test
    public void savesConfigurationWithBackup() throws IOException {
        JsonMarketRepository repository = repository();
        MarketConfiguration first = MarketConfiguration.defaults().withMaxOfferPrice(new BigDecimal("2"));
        MarketConfiguration second = first.withAutoMatchOnSubmit(true);
        repository.saveConfiguration(first);
        repository.saveConfiguration(second);
        assertEquals(second, repository.loadConfiguration().get());

        write(repository.getConfigFile(), "{corrompu");
        assertEquals(first, repository.loadConfiguration().get()); // copie de sauvegarde
        repository.saveConfiguration(second); // le fichier corrompu n'écrase pas la sauvegarde
        Files.delete(repository.getConfigFile());
        assertEquals(first, repository.loadConfiguration().get());
    }

    @Test
    public void reportsUnreadableConfiguration() throws IOException {
        JsonMarketRepository repository = repository();
        Files.createDirectories(repository.getDirectory());
        write(repository.getConfigFile(), "{");
        assertThrows(MarketPersistenceException.class, repository::loadConfiguration);
        write(repository.getDirectory().resolve("market-config.json.bak"), "{");
        assertThrows(MarketPersistenceException.class, repository::loadConfiguration);
    }

    @Test
    public void completesPartialConfigurationWithDefaults() throws IOException {
        JsonMarketRepository repository = repository();
        Files.createDirectories(repository.getDirectory());
        write(repository.getConfigFile(), "{}");
        assertEquals(MarketConfiguration.defaults(), repository.loadConfiguration().get());
        write(repository.getConfigFile(), "{\"pricingStrategy\":\"FIXED\",\"pricingParameters\":{\"communityPrice\":0.2},"
                + "\"maxOfferPrice\":3,\"autoMatchOnSubmit\":\"true\"}");
        MarketConfiguration configuration = repository.loadConfiguration().get();
        assertEquals("0.2", configuration.getPricingParameters().get("communityPrice"));
        assertEquals(new BigDecimal("3"), configuration.getMaxOfferPrice());
        assertTrue(configuration.isAutoMatchOnSubmit());
    }

    @Test
    public void supportsConcurrentAppends() throws Exception {
        final JsonMarketRepository repository = repository();
        repository.initialize();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> tasks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            final String info = "e" + i;
            tasks.add(pool.submit(() -> repository.append(event(info))));
        }
        for (Future<?> task : tasks) {
            task.get();
        }
        pool.shutdown();
        JournalReadResult result = repository.reload();
        assertTrue(result.isClean());
        assertEquals(200, result.getEvents().size());
        assertEquals(200, result.getEvents().get(199).getSequence());
    }
}
