package fr.ensta.agoraenergie.market.core;

import fr.ensta.agoraenergie.market.dto.MarketStatisticsDTO;
import fr.ensta.agoraenergie.market.model.Offer;
import fr.ensta.agoraenergie.market.model.OfferStatus;
import fr.ensta.agoraenergie.market.model.Transaction;
import fr.ensta.agoraenergie.market.model.TransactionStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;

/**
 * Calcule les statistiques du marché à partir des offres, des transactions et du carnet.
 * Classe sans état, extraite d'{@link EnergyMarket} pour respecter le principe de responsabilité unique.
 */
final class MarketStatisticsCalculator {

    private MarketStatisticsCalculator() {
    }

    static MarketStatisticsDTO compute(Instant now, boolean running, String strategy, OrderBook book,
                                       Collection<Offer> offers, Collection<Transaction> transactions,
                                       BigDecimal lastTradePrice, long eventCount) {
        long filled = 0;
        long cancelled = 0;
        long expired = 0;
        for (Offer offer : offers) {
            if (offer.getStatus() == OfferStatus.FILLED) {
                filled++;
            } else if (offer.getStatus() == OfferStatus.CANCELLED) {
                cancelled++;
            } else if (offer.getStatus() == OfferStatus.EXPIRED) {
                expired++;
            }
        }
        long executed = 0;
        long failed = 0;
        BigDecimal energy = BigDecimal.ZERO.setScale(Offer.QUANTITY_SCALE);
        BigDecimal value = BigDecimal.ZERO.setScale(Transaction.AMOUNT_SCALE);
        for (Transaction tx : transactions) {
            if (tx.getStatus() == TransactionStatus.EXECUTED) {
                executed++;
                energy = energy.add(tx.getQuantity());
                value = value.add(tx.getTotalAmount());
            } else if (tx.getStatus() == TransactionStatus.CANCELLED
                    || tx.getStatus() == TransactionStatus.REJECTED_NETWORK) {
                failed++;
            }
        }
        BigDecimal average = energy.signum() == 0 ? null : value.divide(energy, Offer.PRICE_SCALE, RoundingMode.HALF_UP);
        return MarketStatisticsDTO.builder()
                .computedAt(now)
                .running(running)
                .pricingStrategy(strategy)
                .activeBuyOffers(book.getBuyOffers().size())
                .activeSellOffers(book.getSellOffers().size())
                .partiallyFilledOffers(book.getPartiallyFilledOffers().size())
                .totalDemand(book.getTotalDemand())
                .totalSupply(book.getTotalSupply())
                .bestBid(book.getBestBid().orElse(null))
                .bestAsk(book.getBestAsk().orElse(null))
                .totalOffers(offers.size())
                .filledOffers(filled)
                .cancelledOffers(cancelled)
                .expiredOffers(expired)
                .executedTransactions(executed)
                .failedTransactions(failed)
                .tradedEnergy(energy)
                .tradedValue(value)
                .averagePrice(average)
                .lastTradePrice(lastTradePrice)
                .historyEventCount(eventCount)
                .build();
    }
}
