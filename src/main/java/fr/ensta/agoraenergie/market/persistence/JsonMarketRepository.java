package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.exception.MarketPersistenceException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Dépôt du marché basé sur des fichiers locaux (aucune base de données).
 *
 * <h2>Fichiers</h2>
 * <ul>
 *     <li>{@code market-history.jsonl} : journal append-only, un événement JSON par ligne ;</li>
 *     <li>{@code market-config.json} : configuration courante (+ {@code market-config.json.bak}).</li>
 * </ul>
 *
 * <h2>Sécurité de l'écriture</h2>
 * <ul>
 *     <li><b>Append-only</b> : chaque événement est ajouté en fin de fichier
 *     ({@link StandardOpenOption#APPEND}) ; le fichier n'est jamais réécrit ni tronqué ;</li>
 *     <li><b>Durabilité</b> : {@link FileChannel#force(boolean)} après chaque ajout (désactivable) ;</li>
 *     <li><b>Concurrence</b> : verrou Java (threads) + {@link FileLock} exclusif (processus) pendant l'écriture ;</li>
 *     <li><b>Lignes invalides</b> : détectées à la lecture, ignorées pour la reconstruction, laissées intactes
 *     dans le fichier et signalées via {@link JournalReadResult#getInvalidLines()} ;</li>
 *     <li><b>Écriture interrompue</b> : si le fichier ne se termine pas par un saut de ligne, le prochain ajout
 *     commence par un saut de ligne afin que la ligne tronquée reste isolée et que le nouvel événement soit valide ;</li>
 *     <li><b>Configuration</b> : écriture dans un fichier temporaire puis déplacement atomique ; la version
 *     précédente est copiée dans {@code .bak} et utilisée si le fichier principal est corrompu.</li>
 * </ul>
 * Hypothèse : un seul processus de marché écrit dans un répertoire donné (le verrou fichier évite
 * l'entrelacement des lignes, mais le cache mémoire n'est pas resynchronisé entre processus ;
 * {@link #reload()} permet une relecture explicite).
 */
public final class JsonMarketRepository implements MarketRepository {

    /** Nom du fichier journal. */
    public static final String HISTORY_FILE_NAME = "market-history.jsonl";
    /** Nom du fichier de configuration. */
    public static final String CONFIG_FILE_NAME = "market-config.json";
    /** Suffixe de la copie de sauvegarde de la configuration. */
    public static final String BACKUP_SUFFIX = ".bak";
    /** Version du format des fichiers. */
    public static final int FORMAT_VERSION = 1;

    private static final int MAX_INVALID_CONTENT_LENGTH = 200;

    private final Path directory;
    private final Path historyFile;
    private final Path configFile;
    private final Path configBackupFile;
    private final boolean forceSync;
    private final Object lock = new Object();

    private List<MarketEvent> events;
    private List<JournalReadResult.InvalidLine> invalidLines;
    private long lastSequence;
    private boolean pendingLineTerminator;

    /**
     * Crée un dépôt avec synchronisation disque après chaque écriture.
     *
     * @param directory répertoire de stockage (créé automatiquement)
     */
    public JsonMarketRepository(Path directory) {
        this(directory, true);
    }

    /**
     * @param directory répertoire de stockage (créé automatiquement)
     * @param forceSync {@code true} pour forcer l'écriture physique après chaque événement
     */
    public JsonMarketRepository(Path directory, boolean forceSync) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        this.historyFile = this.directory.resolve(HISTORY_FILE_NAME);
        this.configFile = this.directory.resolve(CONFIG_FILE_NAME);
        this.configBackupFile = this.directory.resolve(CONFIG_FILE_NAME + BACKUP_SUFFIX);
        this.forceSync = forceSync;
    }

    @Override
    public void initialize() {
        synchronized (lock) {
            try {
                Files.createDirectories(directory);
                if (!Files.exists(historyFile)) {
                    try {
                        Files.createFile(historyFile);
                    } catch (FileAlreadyExistsException ignored) {
                        // créé entre-temps par un autre processus : rien à faire
                    }
                }
            } catch (IOException e) {
                throw new MarketPersistenceException("Impossible de créer le stockage du marché dans " + directory, e);
            }
            loadIfNeeded();
        }
    }

    @Override
    public MarketEvent append(MarketEvent event) {
        Objects.requireNonNull(event, "event");
        synchronized (lock) {
            loadIfNeeded();
            MarketEvent stored = event.withSequence(lastSequence + 1);
            String line = JsonCodec.write(toJson(stored));
            byte[] bytes = ((pendingLineTerminator ? "\n" : "") + line + "\n").getBytes(StandardCharsets.UTF_8);
            try {
                Files.createDirectories(directory);
                try (FileChannel channel = FileChannel.open(historyFile, StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE, StandardOpenOption.APPEND);
                     FileLock ignored = channel.lock()) {
                    ByteBuffer buffer = ByteBuffer.wrap(bytes);
                    while (buffer.hasRemaining()) {
                        channel.write(buffer);
                    }
                    if (forceSync) {
                        channel.force(true);
                    }
                }
            } catch (IOException e) {
                pendingLineTerminator = !endsWithNewline();
                throw new MarketPersistenceException("Échec d'écriture dans le journal " + historyFile, e);
            }
            pendingLineTerminator = false;
            lastSequence = stored.getSequence();
            events.add(stored);
            return stored;
        }
    }

    @Override
    public JournalReadResult readJournal() {
        synchronized (lock) {
            loadIfNeeded();
            return new JournalReadResult(events, invalidLines);
        }
    }

    /**
     * Force la relecture complète du journal depuis le disque (lecture seule).
     *
     * @return le résultat de la relecture
     */
    public JournalReadResult reload() {
        synchronized (lock) {
            events = null;
            loadIfNeeded();
            return new JournalReadResult(events, invalidLines);
        }
    }

    @Override
    public Optional<MarketConfiguration> loadConfiguration() {
        synchronized (lock) {
            if (!Files.exists(configFile) && !Files.exists(configBackupFile)) {
                return Optional.empty();
            }
            Exception mainError = null;
            if (Files.exists(configFile)) {
                try {
                    return Optional.of(readConfiguration(configFile));
                } catch (IOException | RuntimeException e) {
                    mainError = e;
                }
            }
            if (Files.exists(configBackupFile)) {
                try {
                    return Optional.of(readConfiguration(configBackupFile));
                } catch (IOException | RuntimeException e) {
                    MarketPersistenceException ex = new MarketPersistenceException(
                            "Configuration du marché illisible (fichier principal et sauvegarde) dans " + directory, e);
                    if (mainError != null) {
                        ex.addSuppressed(mainError);
                    }
                    throw ex;
                }
            }
            throw new MarketPersistenceException("Configuration du marché illisible : " + configFile, mainError);
        }
    }

    @Override
    public void saveConfiguration(MarketConfiguration configuration) {
        Objects.requireNonNull(configuration, "configuration");
        synchronized (lock) {
            Path temp = directory.resolve(CONFIG_FILE_NAME + ".tmp");
            try {
                Files.createDirectories(directory);
                byte[] bytes = (JsonCodec.writePretty(configurationToJson(configuration)) + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                    ByteBuffer buffer = ByteBuffer.wrap(bytes);
                    while (buffer.hasRemaining()) {
                        channel.write(buffer);
                    }
                    channel.force(true);
                }
                if (Files.exists(configFile) && isReadableConfiguration(configFile)) {
                    Files.copy(configFile, configBackupFile, StandardCopyOption.REPLACE_EXISTING);
                }
                try {
                    Files.move(temp, configFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, configFile, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                throw new MarketPersistenceException("Échec d'écriture de la configuration " + configFile, e);
            }
        }
    }

    @Override
    public String getLocation() {
        return directory.toString();
    }

    /** @return le chemin du journal */
    public Path getHistoryFile() {
        return historyFile;
    }

    /** @return le chemin du fichier de configuration */
    public Path getConfigFile() {
        return configFile;
    }

    /** @return le répertoire de stockage */
    public Path getDirectory() {
        return directory;
    }

    // ============================================================== lecture

    private void loadIfNeeded() {
        if (events != null) {
            return;
        }
        List<MarketEvent> loaded = new ArrayList<>();
        List<JournalReadResult.InvalidLine> invalid = new ArrayList<>();
        long maxSequence = 0;
        boolean missingTerminator = false;
        if (Files.exists(historyFile)) {
            byte[] content;
            try {
                content = Files.readAllBytes(historyFile);
            } catch (IOException e) {
                throw new MarketPersistenceException("Impossible de lire le journal " + historyFile, e);
            }
            missingTerminator = content.length > 0 && content[content.length - 1] != '\n';
            String[] lines = new String(content, StandardCharsets.UTF_8).split("\n", -1);
            int lineCount = missingTerminator ? lines.length : lines.length - 1;
            for (int i = 0; i < lineCount; i++) {
                String raw = lines[i];
                if (raw.endsWith("\r")) {
                    raw = raw.substring(0, raw.length() - 1);
                }
                if (raw.trim().isEmpty()) {
                    continue;
                }
                boolean lastLine = i == lineCount - 1;
                try {
                    MarketEvent event = fromJson(JsonCodec.parseObject(raw));
                    if (event.getSequence() <= maxSequence) {
                        event = event.withSequence(maxSequence + 1);
                    }
                    maxSequence = event.getSequence();
                    loaded.add(event);
                } catch (RuntimeException e) {
                    invalid.add(new JournalReadResult.InvalidLine(i + 1, abbreviate(raw),
                            e.getClass().getSimpleName() + " : " + e.getMessage(), lastLine && missingTerminator));
                }
            }
        }
        events = loaded;
        invalidLines = invalid;
        lastSequence = maxSequence;
        pendingLineTerminator = missingTerminator;
    }

    private boolean endsWithNewline() {
        try (FileChannel channel = FileChannel.open(historyFile, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size == 0) {
                return true;
            }
            ByteBuffer one = ByteBuffer.allocate(1);
            channel.read(one, size - 1);
            return one.get(0) == '\n';
        } catch (IOException e) {
            return false;
        }
    }

    private static String abbreviate(String raw) {
        return raw.length() <= MAX_INVALID_CONTENT_LENGTH ? raw : raw.substring(0, MAX_INVALID_CONTENT_LENGTH) + "...";
    }

    // ======================================================= conversion JSON

    private static Map<String, Object> toJson(MarketEvent event) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", event.getId());
        json.put("sequence", event.getSequence());
        json.put("type", event.getType().name());
        json.put("category", event.getType().getCategory().name());
        json.put("timestamp", event.getTimestamp().toString());
        json.put("offerId", event.getOfferId().orElse(null));
        json.put("transactionId", event.getTransactionId().orElse(null));
        json.put("participantId", event.getParticipantId().orElse(null));
        json.put("outcome", event.getOutcome().name());
        json.put("reason", event.getReason().orElse(null));
        json.put("data", new LinkedHashMap<String, Object>(event.getData()));
        return json;
    }

    private static MarketEvent fromJson(Map<String, Object> json) {
        MarketEvent.Builder builder = MarketEvent.builder(
                MarketEventType.valueOf(requireString(json, "type")),
                Instant.parse(requireString(json, "timestamp")))
                .id(requireString(json, "id"))
                .offerId(optionalString(json, "offerId"))
                .transactionId(optionalString(json, "transactionId"))
                .participantId(optionalString(json, "participantId"))
                .reason(optionalString(json, "reason"));
        Object sequence = json.get("sequence");
        if (sequence instanceof BigDecimal) {
            builder.sequence(((BigDecimal) sequence).longValueExact());
        }
        String outcome = optionalString(json, "outcome");
        builder.outcome(outcome == null ? MarketEvent.Outcome.INFO : MarketEvent.Outcome.valueOf(outcome));
        Object data = json.get("data");
        if (data instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) data).entrySet()) {
                builder.put(String.valueOf(e.getKey()), e.getValue());
            }
        } else if (data != null) {
            throw new IllegalArgumentException("Le champ 'data' doit être un objet");
        }
        return builder.build();
    }

    private static Map<String, Object> configurationToJson(MarketConfiguration c) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("formatVersion", FORMAT_VERSION);
        json.put("updatedAt", Instant.now().toString());
        json.put(MarketConfiguration.KEY_PRICING_STRATEGY, c.getPricingStrategyName());
        json.put("pricingParameters", new LinkedHashMap<String, Object>(c.getPricingParameters()));
        json.put(MarketConfiguration.KEY_DEFAULT_OFFER_VALIDITY, c.getDefaultOfferValidity().toString());
        json.put(MarketConfiguration.KEY_MAX_OFFER_PRICE, c.getMaxOfferPrice().toPlainString());
        json.put(MarketConfiguration.KEY_CHECK_RESOURCES, c.isCheckResourcesOnSubmission());
        json.put(MarketConfiguration.KEY_AUTO_MATCH, c.isAutoMatchOnSubmit());
        return json;
    }

    private static MarketConfiguration readConfiguration(Path file) throws IOException {
        Map<String, Object> json = JsonCodec.parseObject(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        MarketConfiguration defaults = MarketConfiguration.defaults();
        Map<String, String> params = new LinkedHashMap<>();
        Object rawParams = json.get("pricingParameters");
        if (rawParams instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) rawParams).entrySet()) {
                params.put(String.valueOf(e.getKey()), e.getValue() instanceof BigDecimal
                        ? ((BigDecimal) e.getValue()).toPlainString() : String.valueOf(e.getValue()));
            }
        }
        String strategy = optionalString(json, MarketConfiguration.KEY_PRICING_STRATEGY);
        String validity = optionalString(json, MarketConfiguration.KEY_DEFAULT_OFFER_VALIDITY);
        String maxPrice = optionalString(json, MarketConfiguration.KEY_MAX_OFFER_PRICE);
        return new MarketConfiguration(
                strategy == null ? defaults.getPricingStrategyName() : strategy,
                strategy == null ? defaults.getPricingParameters() : params,
                validity == null ? defaults.getDefaultOfferValidity() : Duration.parse(validity),
                maxPrice == null ? defaults.getMaxOfferPrice() : new BigDecimal(maxPrice),
                optionalBoolean(json, MarketConfiguration.KEY_CHECK_RESOURCES, defaults.isCheckResourcesOnSubmission()),
                optionalBoolean(json, MarketConfiguration.KEY_AUTO_MATCH, defaults.isAutoMatchOnSubmit()));
    }

    private static boolean isReadableConfiguration(Path file) {
        try {
            readConfiguration(file);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String requireString(Map<String, Object> json, String key) {
        String value = optionalString(json, key);
        if (value == null) {
            throw new IllegalArgumentException("Champ obligatoire absent : " + key);
        }
        return value;
    }

    private static String optionalString(Map<String, Object> json, String key) {
        Object value = json.get(key);
        if (value == null) {
            return null;
        }
        return value instanceof BigDecimal ? ((BigDecimal) value).toPlainString() : value.toString();
    }

    private static boolean optionalBoolean(Map<String, Object> json, String key, boolean defaultValue) {
        Object value = json.get(key);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return value == null ? defaultValue : Boolean.parseBoolean(value.toString());
    }
}
