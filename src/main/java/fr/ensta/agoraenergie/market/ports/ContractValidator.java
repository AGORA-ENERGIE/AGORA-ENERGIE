package fr.ensta.agoraenergie.market.ports;

import fr.ensta.agoraenergie.market.exception.ExpiredContractException;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Validation des contrats des participants (port vers le module « Contrats » :
 * {@code Contract}, {@code FixedContract}, {@code VariableContract}, {@code CommunityContract}).
 * <p>
 * Les implémentations doivent être thread-safe.
 */
public interface ContractValidator {

    /**
     * @param participantId participant
     * @param at            instant de vérification
     * @return {@code true} si le participant dispose d'un contrat valide l'autorisant à échanger
     */
    boolean hasValidContract(String participantId, Instant at);

    /**
     * Vérifie les conditions contractuelles d'un échange précis. L'implémentation par défaut
     * exige un contrat valide pour l'acheteur et pour le vendeur ; le module Contrats peut la
     * redéfinir pour ajouter des règles (plafond de volume, contrepartie autorisée...).
     *
     * @param buyerId  acheteur
     * @param sellerId vendeur
     * @param quantity quantité échangée (kWh)
     * @param at       instant de l'échange
     * @throws ExpiredContractException si une condition contractuelle n'est pas remplie
     */
    default void validateTradeConditions(String buyerId, String sellerId, BigDecimal quantity, Instant at)
            throws ExpiredContractException {
        if (!hasValidContract(buyerId, at)) {
            throw new ExpiredContractException(buyerId, "Contrat invalide ou expiré pour l'acheteur '" + buyerId + "'");
        }
        if (!hasValidContract(sellerId, at)) {
            throw new ExpiredContractException(sellerId, "Contrat invalide ou expiré pour le vendeur '" + sellerId + "'");
        }
    }
}
