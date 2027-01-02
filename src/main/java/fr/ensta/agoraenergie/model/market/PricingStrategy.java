package fr.ensta.agoraenergie.model.market;

import java.time.LocalDateTime;

/**
 * Strategy contract for determining clearing prices in the peer-to-peer energy market.
 */
public interface PricingStrategy {

    /**
     * Computes the clearing unit price for a matched pair of buy and sell offers.
     *
     * @param buyOffer  matched purchase offer
     * @param sellOffer matched sale offer
     * @param instant   simulation timestamp
     * @return clearing unit price in EUR/kWh
     */
    double computeClearingPrice(Offer buyOffer, Offer sellOffer, LocalDateTime instant);

    /**
     * Returns the reference market price at the given instant when no explicit match is evaluated.
     *
     * @param instant simulation timestamp
     * @return reference unit price in EUR/kWh
     */
    double getReferencePrice(LocalDateTime instant);
}
