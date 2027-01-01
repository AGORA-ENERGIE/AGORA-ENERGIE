package fr.ensta.agoraenergie.market.ports;

import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;

import java.math.BigDecimal;

/**
 * Participant vu par le marché (port d'entrée/sortie vers le module « Membres »).
 * <p>
 * Le marché ne dépend d'aucune classe concrète de membre ({@code CommunityMember},
 * {@code ResidentialProsumer}...) : le module Membres fournit un adaptateur implémentant
 * cette interface et l'enregistre via {@code MarketService#registerParticipant}.
 * <p>
 * <b>Contrat</b> : les implémentations doivent être thread-safe pour {@link #debit} et
 * {@link #credit} (le marché les appelle sous verrou, mais d'autres modules peuvent modifier
 * le solde en parallèle). Les montants sont en euros, avec 2 décimales.
 */
public interface MarketParticipant {

    /**
     * @return l'identifiant unique et stable du participant (identique dans tous les modules)
     */
    String getParticipantId();

    /**
     * @return un nom lisible (par défaut l'identifiant)
     */
    default String getDisplayName() {
        return getParticipantId();
    }

    /**
     * @return le solde disponible en euros
     */
    BigDecimal getBalance();

    /**
     * Débite le compte du participant.
     *
     * @param amount montant strictement positif
     * @throws InsufficientBalanceException si le solde est insuffisant (le solde reste alors inchangé)
     */
    void debit(BigDecimal amount) throws InsufficientBalanceException;

    /**
     * Crédite le compte du participant.
     *
     * @param amount montant strictement positif
     */
    void credit(BigDecimal amount);

    /**
     * @param amount montant
     * @return {@code true} si le solde couvre le montant
     */
    default boolean canAfford(BigDecimal amount) {
        return getBalance().compareTo(amount) >= 0;
    }
}
