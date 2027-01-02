package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.ports.ContractValidator;
import fr.ensta.agoraenergie.model.member.CommunityMember;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-safe hexagonal adapter implementing {@link ContractValidator} by inspecting
 * the active {@link fr.ensta.agoraenergie.model.contract.Contract} held by each registered
 * {@link CommunityMember}.
 */
public final class MemberContractValidator implements ContractValidator {

    /** Registry of community members indexed by participant ID. */
    private final Map<String, CommunityMember> members;

    /** Time zone used to convert market {@link Instant} values to contract {@link LocalDate} values. */
    private final ZoneId zoneId;

    /**
     * Creates a contract validator backed by the given member registry using UTC date conversion.
     *
     * @param members thread-safe map of member ID to {@link CommunityMember} (non-null)
     */
    public MemberContractValidator(Map<String, CommunityMember> members) {
        this(members, ZoneOffset.UTC);
    }

    /**
     * Creates a contract validator backed by the given member registry and explicit time zone.
     *
     * @param members thread-safe map of member ID to {@link CommunityMember} (non-null)
     * @param zoneId  time zone for instant-to-date conversion (non-null)
     */
    public MemberContractValidator(Map<String, CommunityMember> members, ZoneId zoneId) {
        this.members = Objects.requireNonNull(members, "Members map must not be null.");
        this.zoneId = Objects.requireNonNull(zoneId, "ZoneId must not be null.");
    }

    @Override
    public boolean hasValidContract(String participantId, Instant at) {
        if (participantId == null || at == null) {
            return false;
        }
        CommunityMember member = members.get(participantId);
        if (member == null || member.getContract() == null) {
            return false;
        }
        LocalDate referenceDate = LocalDate.ofInstant(at, zoneId);
        return member.getContract().isActiveOn(referenceDate);
    }
}
