package fr.ensta.agoraenergie.model.market;

/**
 * Direction of an energy market order.
 */
public enum OfferType {
    /**
     * Bid to purchase energy from the peer-to-peer market.
     */
    BUY,

    /**
     * Ask to sell surplus energy to the peer-to-peer market.
     */
    SELL
}
