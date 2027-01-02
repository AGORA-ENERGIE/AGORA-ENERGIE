package fr.ensta.agoraenergie.model.market;

import fr.ensta.agoraenergie.model.exception.ExpiredContractException;
import fr.ensta.agoraenergie.model.exception.GridCapacityException;
import fr.ensta.agoraenergie.model.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.model.exception.InvalidOfferException;
import fr.ensta.agoraenergie.model.network.NetworkZone;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Local stub representing the peer-to-peer energy market order book and clearing engine.
 */
public class EnergyMarket {

    /**
     * Default reference market price in EUR/kWh used when no custom pricing strategy is configured.
     */
    private static final double DEFAULT_MARKET_PRICE_EUR_PER_KWH = 0.16;

    /**
     * Active order book containing pending buy and sell offers.
     */
    private final List<Offer> orderBook;

    /**
     * Historical log of processed transactions.
     */
    private final List<Transaction> transactions;

    /**
     * Active pricing strategy governing market price formation.
     */
    private PricingStrategy pricingStrategy;

    /**
     * Creates an empty peer-to-peer energy market with a default fixed reference price.
     */
    public EnergyMarket() {
        this.orderBook = new ArrayList<>();
        this.transactions = new ArrayList<>();
        this.pricingStrategy = new DefaultFixedPricingStrategy();
    }

    /**
     * Submits a new buy or sell offer to the market order book.
     *
     * @param offer candidate market offer
     * @throws InvalidOfferException    if the offer is null
     * @throws ExpiredContractException if the issuer's contract has expired at the offer timestamp
     */
    public void submitOffer(Offer offer) throws InvalidOfferException, ExpiredContractException {
        if (offer == null) {
            throw new InvalidOfferException("Submitted offer must not be null");
        }
        if (offer.getIssuer().getContract().isExpired(offer.getTimestamp())) {
            throw new ExpiredContractException(
                    "Contract expired for member " + offer.getIssuer().getId());
        }
        orderBook.add(offer);
    }

    /**
     * Withdraws an existing offer from the active order book.
     *
     * @param offer offer to remove
     */
    public void withdrawOffer(Offer offer) {
        orderBook.remove(offer);
    }

    /**
     * Matches compatible buy and sell offers currently sitting in the order book.
     *
     * @param instant simulation timestamp
     * @param zone    hosting network zone used for capacity and line-loss checks
     * @return immutable list of transactions created during this clearing round
     * @throws GridCapacityException        if a matched transfer violates zone capacity
     * @throws InsufficientBalanceException if a matched buyer lacks sufficient funds
     */
    public List<Transaction> matchOrders(LocalDateTime instant, NetworkZone zone)
            throws GridCapacityException, InsufficientBalanceException {
        if (instant == null || zone == null) {
            throw new IllegalArgumentException("Instant and network zone must not be null");
        }
        // minimal stub clearing logic; replaced by colleague's market engine on integration
        List<Offer> buyOffers = orderBook.stream()
                .filter(offer -> offer.getType() == OfferType.BUY)
                .toList();
        List<Offer> sellOffers = new ArrayList<>(orderBook.stream()
                .filter(offer -> offer.getType() == OfferType.SELL)
                .toList());

        List<Transaction> stepTransactions = new ArrayList<>();
        for (Offer buy : buyOffers) {
            for (int i = 0; i < sellOffers.size(); i++) {
                Offer sell = sellOffers.get(i);
                if (!buy.getIssuer().getId().equals(sell.getIssuer().getId())
                        && buy.getLimitPrice() >= sell.getLimitPrice()) {
                    double tradedQty = Math.min(buy.getQuantity(), sell.getQuantity());
                    double price = pricingStrategy.computeClearingPrice(buy, sell, instant);
                    double totalCost = tradedQty * price;
                    if (buy.getIssuer().getBalance() < totalCost) {
                        throw new InsufficientBalanceException(
                                "Insufficient balance for buyer " + buy.getIssuer().getId());
                    }
                    buy.getIssuer().updateBalance(-totalCost);
                    sell.getIssuer().updateBalance(totalCost);
                    Transaction tx = new Transaction(
                            sell.getIssuer(),
                            buy.getIssuer(),
                            tradedQty,
                            price,
                            TransactionStatus.EXECUTED,
                            instant);
                    transactions.add(tx);
                    stepTransactions.add(tx);
                    orderBook.remove(buy);
                    orderBook.remove(sell);
                    sellOffers.remove(i);
                    break;
                }
            }
        }
        return List.copyOf(stepTransactions);
    }

    /**
     * Returns the current reference market price at the given instant.
     *
     * @param instant simulation timestamp
     * @return reference market price in EUR/kWh
     */
    public double getCurrentMarketPrice(LocalDateTime instant) {
        return pricingStrategy.getReferencePrice(instant);
    }

    /**
     * Configures the active market pricing strategy.
     *
     * @param pricingStrategy new pricing strategy
     * @throws IllegalArgumentException if pricingStrategy is null
     */
    public void setPricingStrategy(PricingStrategy pricingStrategy) {
        if (pricingStrategy == null) {
            throw new IllegalArgumentException("PricingStrategy must not be null");
        }
        this.pricingStrategy = pricingStrategy;
    }

    /**
     * Returns the active pricing strategy.
     *
     * @return active pricing strategy
     */
    public PricingStrategy getPricingStrategy() {
        return pricingStrategy;
    }

    /**
     * Returns an immutable view of the active order book.
     *
     * @return unmodifiable list of pending offers
     */
    public List<Offer> getOrderBook() {
        return List.copyOf(orderBook);
    }

    /**
     * Returns an immutable view of all recorded market transactions.
     *
     * @return unmodifiable list of transactions
     */
    public List<Transaction> getTransactions() {
        return List.copyOf(transactions);
    }

    private static final class DefaultFixedPricingStrategy implements PricingStrategy {

        @Override
        public double computeClearingPrice(Offer buyOffer, Offer sellOffer, LocalDateTime instant) {
            return (buyOffer.getLimitPrice() + sellOffer.getLimitPrice()) / 2.0;
        }

        @Override
        public double getReferencePrice(LocalDateTime instant) {
            return DEFAULT_MARKET_PRICE_EUR_PER_KWH;
        }
    }
}
