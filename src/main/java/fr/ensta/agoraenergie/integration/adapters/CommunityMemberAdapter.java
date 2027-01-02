package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.ports.MarketParticipant;
import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Thread-safe hexagonal adapter bridging a domain {@link CommunityMember} to the
 * {@link MarketParticipant} port required by the energy market engine.
 */
public final class CommunityMemberAdapter implements MarketParticipant {

    /** Underlying community member entity. */
    private final CommunityMember member;

    /**
     * Creates a market participant adapter backed by the specified {@link CommunityMember}.
     *
     * @param member community member to adapt (non-null)
     * @throws NullPointerException if {@code member} is null
     */
    public CommunityMemberAdapter(CommunityMember member) {
        this.member = Objects.requireNonNull(member, "CommunityMember must not be null.");
    }

    /**
     * Returns the adapted {@link CommunityMember}.
     *
     * @return underlying community member
     */
    public CommunityMember getMember() {
        return member;
    }

    @Override
    public String getParticipantId() {
        return member.getId();
    }

    @Override
    public String getDisplayName() {
        return member.getName();
    }

    @Override
    public BigDecimal getBalance() {
        synchronized (member) {
            return BigDecimal.valueOf(member.getBalance()).setScale(2, RoundingMode.HALF_UP);
        }
    }

    @Override
    public boolean canAfford(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return false;
        }
        synchronized (member) {
            BigDecimal spendingPower = BigDecimal.valueOf(member.getBalance() - member.getMinAllowedBalance())
                    .setScale(2, RoundingMode.HALF_UP);
            return spendingPower.compareTo(amount) >= 0;
        }
    }

    @Override
    public void debit(BigDecimal amount) throws InsufficientBalanceException {
        Objects.requireNonNull(amount, "Debit amount must not be null.");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Debit amount must be strictly positive.");
        }
        synchronized (member) {
            BigDecimal spendingPower = BigDecimal.valueOf(member.getBalance() - member.getMinAllowedBalance())
                    .setScale(2, RoundingMode.HALF_UP);
            if (spendingPower.compareTo(amount) < 0) {
                throw new InsufficientBalanceException(getParticipantId(), amount, getBalance());
            }
            member.debit(amount.doubleValue());
        }
    }

    @Override
    public void credit(BigDecimal amount) {
        Objects.requireNonNull(amount, "Credit amount must not be null.");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Credit amount must be strictly positive.");
        }
        synchronized (member) {
            member.credit(amount.doubleValue());
        }
    }
}
