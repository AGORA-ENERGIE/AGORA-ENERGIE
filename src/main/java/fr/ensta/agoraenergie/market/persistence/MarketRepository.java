package fr.ensta.agoraenergie.market.persistence;

import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;

import java.util.Optional;

/**
 * Port de persistance du marché : journal d'événements append-only et configuration.
 * <p>
 * L'implémentation fournie est {@link JsonMarketRepository} (fichiers JSONL/JSON locaux).
 * Toute erreur d'accès est signalée par une
 * {@link fr.ensta.agoraenergie.market.exception.MarketPersistenceException}.
 * Les implémentations doivent être thread-safe.
 */
public interface MarketRepository {

    /**
     * Crée si nécessaire le répertoire et les fichiers de stockage, puis charge le journal.
     */
    void initialize();

    /**
     * Ajoute un événement à la fin du journal. Les événements existants ne sont jamais
     * modifiés ni supprimés.
     *
     * @param event événement à écrire
     * @return l'événement tel qu'enregistré (avec son numéro de séquence)
     */
    MarketEvent append(MarketEvent event);

    /**
     * Lit le journal sans le modifier.
     *
     * @return les événements valides et les lignes invalides détectées
     */
    JournalReadResult readJournal();

    /**
     * @return la configuration enregistrée, ou vide si aucune configuration n'existe encore
     */
    Optional<MarketConfiguration> loadConfiguration();

    /**
     * Enregistre la configuration (remplacement atomique, la version précédente est conservée
     * dans une copie de sauvegarde).
     *
     * @param configuration configuration à enregistrer
     */
    void saveConfiguration(MarketConfiguration configuration);

    /**
     * @return une description de l'emplacement de stockage (chemin du répertoire)
     */
    String getLocation();
}
