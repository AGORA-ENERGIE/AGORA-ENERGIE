package fr.ensta.agoraenergie.integration.adapters;

import fr.ensta.agoraenergie.market.exception.InsufficientBalanceException;
import fr.ensta.agoraenergie.market.model.MarketConfiguration;
import fr.ensta.agoraenergie.market.model.MarketEvent;
import fr.ensta.agoraenergie.market.model.MarketEventType;
import fr.ensta.agoraenergie.model.contract.Contract;
import fr.ensta.agoraenergie.model.contract.FixedContract;
import fr.ensta.agoraenergie.model.member.CommunityMember;
import fr.ensta.agoraenergie.model.member.ResidentialProsumer;
import fr.ensta.agoraenergie.model.network.NetworkZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the hexagonal domain integration adapters bridging Matheus's
 * {@link CommunityMember}, {@link Contract}, and {@link NetworkZone} classes to
 * Irving's energy market ports.
 */
class DomainAdaptersTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    private NetworkZone zone;
    private ResidentialProsumer alice;
    private ResidentialProsumer bob;

    @BeforeEach
    void setUp() {
        zone = new NetworkZone("ZONE-ADAPT", 50.0, 0.02);
        Contract validContract = new FixedContract("CTR-A", START, END, 10.0, 0.25, 0.10);
        Contract expiredContract = new FixedContract("CTR-B", START, LocalDate.of(2026, 3, 1), 10.0, 0.25, 0.10);

        alice = new ResidentialProsumer(
                "ALICE", "Alice House", "1 Rue Nord", 1.0, 20.0, 10.0, 30.0,
                validContract, 2, true, false);
        bob = new ResidentialProsumer(
                "BOB", "Bob House", "2 Rue Sud", 3.5, 40.0, 10.0, 30.0,
                expiredContract, 2, false, false);
        zone.addMember(alice);
        zone.addMember(bob);
    }

    @Test
    void communityMemberAdapterShouldDelegateBalanceCreditDebitAndOverdraft() throws Exception {
        CommunityMemberAdapter adapter = new CommunityMemberAdapter(alice);

        assertEquals("ALICE", adapter.getParticipantId());
        assertEquals("Alice House", adapter.getDisplayName());
        assertEquals(alice, adapter.getMember());
        assertEquals(new BigDecimal("20.00"), adapter.getBalance());
        // Balance 20 + overdraft 10 = 30 EUR spending power
        assertTrue(adapter.canAfford(new BigDecimal("30.00")));
        assertFalse(adapter.canAfford(new BigDecimal("30.01")));
        assertFalse(adapter.canAfford(null));
        assertFalse(adapter.canAfford(new BigDecimal("-1.00")));

        adapter.debit(new BigDecimal("25.00"));
        assertEquals(new BigDecimal("-5.00"), adapter.getBalance());

        assertThrows(InsufficientBalanceException.class, () -> adapter.debit(new BigDecimal("10.00")));
        assertThrows(IllegalArgumentException.class, () -> adapter.debit(BigDecimal.ZERO));

        adapter.credit(new BigDecimal("15.00"));
        assertEquals(new BigDecimal("10.00"), adapter.getBalance());
        assertThrows(IllegalArgumentException.class, () -> adapter.credit(new BigDecimal("-2.00")));
    }

    @Test
    void memberContractValidatorShouldValidateActiveAndExpiredContracts() {
        Map<String, CommunityMember> registry = new ConcurrentHashMap<>();
        registry.put(alice.getId(), alice);
        registry.put(bob.getId(), bob);

        MemberContractValidator validator = new MemberContractValidator(registry);
        Instant juneInstant = LocalDate.of(2026, 6, 15).atStartOfDay().toInstant(ZoneOffset.UTC);

        assertTrue(validator.hasValidContract("ALICE", juneInstant));
        assertFalse(validator.hasValidContract("BOB", juneInstant));
        assertFalse(validator.hasValidContract("UNKNOWN", juneInstant));
        assertFalse(validator.hasValidContract(null, juneInstant));
        assertFalse(validator.hasValidContract("ALICE", null));
    }

    @Test
    void networkZoneAdapterShouldExposeCapacityLossesAndAllocateTransfers() {
        NetworkZoneAdapter adapter = new NetworkZoneAdapter(zone);

        assertEquals(new BigDecimal("50.000"), adapter.getAvailableTransitCapacity("ALICE", "BOB"));
        assertTrue(adapter.canTransfer("ALICE", "BOB", new BigDecimal("20.000")));
        assertFalse(adapter.canTransfer("ALICE", "BOB", new BigDecimal("60.000")));
        assertFalse(adapter.canTransfer(null, "BOB", new BigDecimal("5.000")));
        assertFalse(adapter.canTransfer("ALICE", "BOB", BigDecimal.ZERO));

        // Distance = |3.5 - 1.0| = 2.5 km -> loss = 20 * (2.5 * 0.02) = 1.000 kWh
        assertEquals(new BigDecimal("1.000"), adapter.computeLosses("ALICE", "BOB", new BigDecimal("20.000")));

        adapter.recordTransfer("ALICE", "BOB", new BigDecimal("20.000"));
        assertEquals(new BigDecimal("30.000"), adapter.getAvailableTransitCapacity("ALICE", "BOB"));
        adapter.recordTransfer("ALICE", "BOB", null);
        assertEquals(new BigDecimal("30.000"), adapter.getAvailableTransitCapacity("ALICE", "BOB"));
    }

    @Test
    void inMemoryMarketRepositoryShouldAppendEventsAndStoreConfiguration() {
        InMemoryMarketRepository repo = new InMemoryMarketRepository();
        repo.initialize();
        assertEquals("in-memory", repo.getLocation());
        assertTrue(repo.loadConfiguration().isEmpty());
        assertTrue(repo.readJournal().isClean());

        MarketEvent evt = MarketEvent.builder(MarketEventType.MARKET_STARTED, Instant.now()).build();
        MarketEvent stored = repo.append(evt);
        assertEquals(1L, stored.getSequence());
        assertEquals(1, repo.readJournal().getEvents().size());

        MarketConfiguration config = MarketConfiguration.defaults();
        repo.saveConfiguration(config);
        assertTrue(repo.loadConfiguration().isPresent());
    }
}
