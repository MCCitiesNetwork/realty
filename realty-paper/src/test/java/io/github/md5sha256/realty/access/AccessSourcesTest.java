package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountMember;
import io.paradaux.treasury.model.economy.AccountType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

class AccessSourcesTest {

    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();

    private final TreasuryApi treasury = Mockito.mock(TreasuryApi.class);
    private final Map<Integer, FirmStaff.Result> firms = new HashMap<>();
    private final AtomicInteger staffReads = new AtomicInteger();
    private final AccessSources sources = new AccessSources(new TitleOwners(treasury), accountId -> {
        staffReads.incrementAndGet();
        return firms.getOrDefault(accountId, new FirmStaff.Result.NoFirm());
    });

    private static PlotAccessEntity entry(int accountId, AccountKind kind, String role) {
        return new PlotAccessEntity(1, 1, accountId, kind, role, null, LocalDateTime.now());
    }

    private static FirmStaff.Result.Staff staff(boolean disbanded) {
        return new FirmStaff.Result.Staff(3, disbanded, BOSS,
                disbanded ? Map.of() : Map.of(STEVE, "Architect", ANNA, "Cook"), "Acme");
    }

    private Optional<Set<UUID>> members(PlotAccessEntity... entries) {
        return sources.members(List.of(entries));
    }

    @Test
    void allStaff_includeTheProprietor() {
        firms.put(5, staff(false));

        Assertions.assertEquals(Optional.of(Set.of(BOSS, STEVE, ANNA)), members(entry(5, AccountKind.BUSINESS, "")));
    }

    @Test
    void aRole_matchesWithoutRegardToCase_andADeletedOneMatchesNobody() {
        firms.put(5, staff(false));

        Assertions.assertEquals(Optional.of(Set.of(STEVE)), members(entry(5, AccountKind.BUSINESS, "architect")));
        Assertions.assertEquals(Optional.of(Set.of()), members(entry(5, AccountKind.BUSINESS, "Plumber")));
        Assertions.assertEquals(Set.of(), sources.problems());
    }

    @Test
    void aGovernmentAccount_letsInItsMembers() {
        Mockito.when(treasury.getAccountById(7))
                .thenReturn(TestAccounts.account(7, AccountType.GOVERNMENT, "Interior"));
        AccountMember member = Mockito.mock(AccountMember.class);
        Mockito.when(member.getMemberUuid()).thenReturn(ANNA);
        Mockito.when(treasury.getMembers(7)).thenReturn(List.of(member));

        Assertions.assertEquals(Optional.of(Set.of(ANNA)), members(entry(7, AccountKind.GOVERNMENT, "")));
    }

    @Test
    void noEntries_letInNobody() {
        Assertions.assertEquals(Optional.of(Set.of()), members());
    }

    @Test
    void oneSourceThatCannotBeRead_makesTheWholeAnswerUnknown() {
        firms.put(5, staff(false));
        firms.put(6, new FirmStaff.Result.Unavailable("Business is off"));

        Assertions.assertEquals(Optional.empty(),
                members(entry(5, AccountKind.BUSINESS, ""), entry(6, AccountKind.BUSINESS, "")));
        Assertions.assertEquals(Set.of("Business is off"), sources.problems());
    }

    @Test
    void aClosedFirmOrAccount_letsInNobody_andIsReported() {
        firms.put(5, staff(true));
        Mockito.when(treasury.getAccountById(7)).thenReturn(Account.builder().accountId(7)
                .accountType(AccountType.GOVERNMENT).isArchived(true).build());
        firms.put(8, staff(false));

        Assertions.assertEquals(Optional.of(Set.of(BOSS, STEVE, ANNA)), members(entry(5, AccountKind.BUSINESS, ""),
                entry(6, AccountKind.BUSINESS, ""), entry(7, AccountKind.GOVERNMENT, ""),
                entry(8, AccountKind.BUSINESS, "")));
        Assertions.assertEquals(3, sources.problems().size());
    }

    @Test
    void eachFirmAndAccount_isReadOnce() {
        firms.put(5, staff(false));
        for (int i = 0; i < 50; i++) {
            members(entry(5, AccountKind.BUSINESS, ""), entry(5, AccountKind.BUSINESS, "Cook"));
            sources.owners(Party.account(7, AccountKind.GOVERNMENT));
        }

        Assertions.assertEquals(1, staffReads.get());
        Mockito.verify(treasury, Mockito.times(1)).getAccountById(7);
    }
}
