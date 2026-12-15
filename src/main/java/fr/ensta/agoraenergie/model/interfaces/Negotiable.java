package fr.ensta.agoraenergie.model.interfaces;

import fr.ensta.agoraenergie.model.market.Offer;

/**
 * Behavioral contract for market participants able to propose, accept, and withdraw energy offers.
 */
public interface Negotiable {

    /**
     * Proposes a new energy offer to the market.
     *
     * @param offer offer to submit
     */
    void proposeOffer(Offer offer);

    /**
     * Accepts an existing market offer.
     *
     * @param offer offer to accept
     */
    void acceptOffer(Offer offer);

    /**
     * Withdraws a previously submitted market offer.
     *
     * @param offer offer to withdraw
     */
    void withdrawOffer(Offer offer);
}
