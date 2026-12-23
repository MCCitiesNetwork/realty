package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyResolver.Resolution.Resolved;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartyResolverTest {

    /** The account Realty holds instalments in. */
    private static final HoldingAccount HOLDING = HoldingAccount.of(Party.account(900, AccountKind.SYSTEM));

    @Mock
    private Server server;

    @Mock
    private TreasuryApi treasury;

    @Mock
    private RealtyBackend backend;

    @Mock
    private Player onlinePlayer;

    @Mock
    private OfflinePlayer offlinePlayer;

    /** The Business plugin's firms, by name: their default account ids. */
    private final Map<String, Integer> firms = new HashMap<>();
    /** How many times a resolution asked whether Business is enabled. */
    private final AtomicInteger firmReads = new AtomicInteger();

    /** Without the Business plugin: business names are found among the sender's own accounts. */
    private PartyResolver resolver;

    /** With the Business plugin's firm lookup. */
    private PartyResolver withBusiness;

    @BeforeEach
    void setUp() {
        resolver = new PartyResolver(server, treasury, backend, FirmLookup.NONE, HOLDING);
        withBusiness = new PartyResolver(server, treasury, backend, () -> {
            firmReads.incrementAndGet();
            return Optional.of(firmName -> {
                Integer id = firms.get(firmName);
                return id != null ? OptionalInt.of(id) : OptionalInt.empty();
            });
        }, HOLDING);
    }


    private static PartyName name(String typed) {
        return (PartyName) PartyName.parse(typed);
    }

    private static PartyResolver.Resolution resolve(PartyResolver resolver, String typed, @Nullable UUID sender) {
        return resolver.resolve(name(typed), PartyType.ALL, sender);
    }

    private PartyResolver.Resolution resolve(String typed) {
        return resolve(resolver, typed, null);
    }

    private static PartyRefusal refused(String key, String name) {
        return new PartyRefusal(key, name);
    }

    private static PartyRefusal refused(String key, String name, PartyType type) {
        return new PartyRefusal(key, name, Map.of(PartyPlaceholders.TYPE, type.typeName()));
    }

    private static PartyRefusal playerNotFound(String name) {
        return new PartyRefusal(MessageKeys.PARTY_PLAYER_NOT_FOUND, name);
    }

    private static PartyRefusal ambiguous(String name, String choices) {
        return new PartyRefusal(MessageKeys.PARTY_AMBIGUOUS_NAME, name,
                Map.of(PartyPlaceholders.CHOICES, choices));
    }

    private static PartyRefusal notAccepted(String name, String types) {
        return new PartyRefusal(MessageKeys.PARTY_NOT_ACCEPTED, name,
                Map.of(PartyPlaceholders.TYPES, types));
    }

    private void stubOnlinePlayer(String name, UUID uuid) {
        when(server.getPlayerExact(name)).thenReturn(onlinePlayer);
        when(onlinePlayer.getUniqueId()).thenReturn(uuid);
    }

    // --- The account Realty holds instalments in ---

    private void holdingAccountExists() {
        Account account = org.mockito.Mockito.mock(Account.class);
        when(account.getAccountType()).thenReturn(AccountType.SYSTEM);
        org.mockito.Mockito.lenient().when(account.getAccountId()).thenReturn(900);
        when(treasury.getAccountById(900)).thenReturn(account);
    }

    @Test
    void holdingAccount_byId_isRefused() {
        holdingAccountExists();

        Assertions.assertEquals(refused(MessageKeys.PARTY_HOLDING_ACCOUNT, "#900"), resolve("#900"));
        Assertions.assertEquals(refused(MessageKeys.PARTY_HOLDING_ACCOUNT, "#900"), resolve("sys:#900"));
    }

    @Test
    void holdingAccount_throughAGroup_isRefused() {
        holdingAccountExists();
        when(backend.findGroupParty("bankers")).thenReturn(Party.group("bankers", 900, AccountKind.SYSTEM));

        Assertions.assertEquals(refused(MessageKeys.PARTY_HOLDING_ACCOUNT, "bankers"), resolve("grp:bankers"));
    }

    // --- plr: a player ---

    @Test
    void playerPrefix_isAPlayer() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Steve", uuid);

        assertEquals(Resolved.player(uuid, "Steve"), resolve("plr:Steve"));
        verifyNoInteractions(treasury, backend);
    }

    @Test
    void playerPrefix_offlineButHasPlayed_isAPlayer() {
        UUID uuid = UUID.randomUUID();
        when(server.getOfflinePlayerIfCached("Steve")).thenReturn(offlinePlayer);
        when(offlinePlayer.hasPlayedBefore()).thenReturn(true);
        when(offlinePlayer.getUniqueId()).thenReturn(uuid);

        assertEquals(Resolved.player(uuid, "Steve"), resolve("plr:Steve"));
    }

    @Test
    void playerPrefix_neverPlayed_isRefused() {
        assertEquals(playerNotFound("Ghost"), resolve("plr:Ghost"));
    }

    // --- Without Treasury ---

    @Test
    void bareName_withoutTreasury_isAPlayer() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Steve", uuid);

        assertEquals(Resolved.player(uuid, "Steve"), resolve(noTreasury, "Steve", null));
        verifyNoInteractions(backend);
    }

    @Test
    void bareName_withoutTreasury_notAPlayer_isNotFound_asWithTreasury() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(refused(MessageKeys.PARTY_NOT_FOUND, "Ghost"), resolve(noTreasury, "Ghost", null));
    }

    @Test
    void playerPrefix_withoutTreasury_notAPlayer_isPlayerNotFound() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(playerNotFound("Ghost"), resolve(noTreasury, "plr:Ghost", null));
    }

    @Test
    void bareName_withoutTreasury_underAccountsOnly_needsTreasury() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_TREASURY, "Steve"),
                noTreasury.resolve(name("Steve"), PartyType.ACCOUNTS, null));
        verifyNoInteractions(server, backend);
    }

    @Test
    void groupPrefix_withoutTreasury_needsTreasury() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_TREASURY, "Builders"),
                resolve(noTreasury, "grp:Builders", null));
        verifyNoInteractions(backend);
    }

    @Test
    void prefixedName_withoutTreasury_needsTreasury() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_TREASURY, "GovSecurity"),
                resolve(noTreasury, "gov:GovSecurity", UUID.randomUUID()));
    }

    @Test
    void id_withoutTreasury_needsTreasury() {
        PartyResolver noTreasury = new PartyResolver(server, null, backend, FirmLookup.NONE, HOLDING);

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_TREASURY, "#12"), resolve(noTreasury, "#12", null));
    }

    // --- grp: a mapped group ---

    @Test
    void group_mapped() {
        Party.Group group = Party.group("police", 42, AccountKind.GOVERNMENT);
        when(backend.findGroupParty("police")).thenReturn(group);
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "police"));

        assertEquals(Resolved.group(group), resolve("grp:police"));
    }

    @Test
    void group_inCapitals_findsTheMappedGroup() {
        Party.Group group = Party.group("police", 42, AccountKind.GOVERNMENT);
        when(backend.findGroupParty("Police")).thenReturn(group);
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "police"));

        assertEquals(Resolved.group(group), resolve("GRP:Police"));
    }

    @Test
    void group_notMapped_isRefused() {
        assertEquals(refused(MessageKeys.PARTY_GROUP_NOT_MAPPED, "mafia"), resolve("grp:mafia"));
    }

    @Test
    void group_accountNoLongerExists_isRefused() {
        when(backend.findGroupParty("police")).thenReturn(Party.group("police", 42, AccountKind.GOVERNMENT));

        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "police", PartyType.GROUP), resolve("grp:police"));
    }

    @Test
    void group_archivedAccount_isRefused() {
        when(backend.findGroupParty("police")).thenReturn(Party.group("police", 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "police").withArchived(true));

        assertEquals(refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, "police"), resolve("grp:police"));
    }

    @Test
    void group_requiresAuthorization_isRefused() {
        when(backend.findGroupParty("police")).thenReturn(Party.group("police", 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "police").withRequiresAuthorization(true));

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, "police"), resolve("grp:police"));
    }

    @Test
    void group_accountNoLongerOfTheStoredType_isRefused() {
        when(backend.findGroupParty("police")).thenReturn(Party.group("police", 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.BUSINESS, "police"));

        assertEquals(refused(MessageKeys.PARTY_TYPE_MISMATCH, "police", PartyType.GOVERNMENT),
                resolve("grp:police"));
    }

    @Test
    void group_accountNowPersonal_isRefused() {
        when(backend.findGroupParty("police")).thenReturn(Party.group("police", 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.PERSONAL, "Steve"));

        assertEquals(refused(MessageKeys.PARTY_TYPE_MISMATCH, "police", PartyType.GOVERNMENT),
                resolve("grp:police"));
    }

    // --- gov: by name ---

    @Test
    void government_byName() {
        when(treasury.getGovernmentAccountByName("GovSecurity"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "GovSecurity"));

        assertEquals(Resolved.account(42, AccountKind.GOVERNMENT), resolve("gov:GovSecurity"));
    }

    @Test
    void government_notFound_isUnknown() {
        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "Nope", PartyType.GOVERNMENT), resolve("gov:Nope"));
    }

    @Test
    void government_archived_isRefused() {
        when(treasury.getGovernmentAccountByName("GovSecurity"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "GovSecurity").withArchived(true));

        assertEquals(refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, "GovSecurity"), resolve("gov:GovSecurity"));
    }

    @Test
    void government_requiresAuthorization_isRefused() {
        when(treasury.getGovernmentAccountByName("GovSecurity"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "GovSecurity")
                        .withRequiresAuthorization(true));

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, "GovSecurity"), resolve("gov:GovSecurity"));
    }

    // --- bus: and sys: by name ---

    @Test
    void oneResolution_readsWhetherBusinessIsEnabledOnce() {
        firms.put("Acme", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme"));

        resolve(withBusiness, "Acme", UUID.randomUUID());

        assertEquals(1, firmReads.get(), "every type a bare name is looked up as sees Business in one state");
    }

    @Test
    void business_byName_throughTheLookup() {
        firms.put("Acme Inc.", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme Inc."));

        assertEquals(Resolved.account(7, AccountKind.BUSINESS),
                resolve(withBusiness, "bus:\"Acme Inc.\"", null));
        verify(treasury, never()).getAccountsByMember(any(UUID.class));
    }

    @Test
    void business_byName_lookupFindsNone_isUnknown() {
        UUID sender = UUID.randomUUID();

        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "Acme", PartyType.BUSINESS),
                resolve(withBusiness, "bus:Acme", sender));
        // A released firm name must not reach an archived firm's accounts through membership.
        verify(treasury, never()).getAccountsByMember(any(UUID.class));
    }

    @Test
    void business_byName_noLookup_searchesOwnAccounts() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender))
                .thenReturn(List.of(TestAccounts.account(7, AccountType.BUSINESS, "Acme")));

        // Matched without regard to case.
        assertEquals(Resolved.account(7, AccountKind.BUSINESS), resolve(resolver, "bus:acme", sender));
    }

    @Test
    void business_byName_notAMember_isUnknown() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of());

        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "Acme", PartyType.BUSINESS),
                resolve(resolver, "bus:Acme", sender));
    }

    @Test
    void business_twoAccountsWithOneName_isAmbiguous() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of(
                TestAccounts.account(7, AccountType.BUSINESS, "Acme"),
                TestAccounts.account(8, AccountType.BUSINESS, "Acme")));

        assertEquals(refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, "Acme", PartyType.BUSINESS),
                resolve(resolver, "bus:Acme", sender));
    }

    @Test
    void system_fromConsole_needsAnId() {
        assertEquals(refused(MessageKeys.PARTY_CONSOLE_NEEDS_ID, "Mint", PartyType.SYSTEM), resolve("sys:Mint"));
        verifyNoInteractions(treasury);
    }

    @Test
    void business_fromConsole_withoutBusiness_needsAnId() {
        assertEquals(refused(MessageKeys.PARTY_CONSOLE_NEEDS_ID, "Acme", PartyType.BUSINESS), resolve("bus:Acme"));
    }

    @Test
    void business_fromConsole_withBusiness_noFirm_isUnknownNotAnIdRequest() {
        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "Acme", PartyType.BUSINESS),
                resolve(withBusiness, "bus:Acme", null));
    }

    @Test
    void business_fromConsole_withBusiness_isFound() {
        firms.put("Acme", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme"));

        assertEquals(Resolved.account(7, AccountKind.BUSINESS), resolve(withBusiness, "bus:Acme", null));
    }

    @Test
    void system_byName_amongTheSendersAccounts() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of(
                TestAccounts.account(3, AccountType.BUSINESS, "Mint"),
                TestAccounts.account(4, AccountType.SYSTEM, "Mint")));

        assertEquals(Resolved.account(4, AccountKind.SYSTEM), resolve(resolver, "sys:Mint", sender));
    }

    // --- An id ---

    @Test
    void typedId_needsNoMembership() {
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme"));

        assertEquals(Resolved.account(7, AccountKind.BUSINESS), resolve("bus:#7"));
        verify(treasury, never()).getAccountsByMember(any(UUID.class));
    }

    @Test
    void idThatDoesNotExist_isUnknown() {
        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ID, "#99"), resolve("sys:#99"));
    }

    @Test
    void typedIdOfAnotherType_isAMismatch() {
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "GovSecurity"));

        assertEquals(refused(MessageKeys.PARTY_TYPE_MISMATCH, "#42", PartyType.BUSINESS), resolve("bus:#42"));
    }

    @Test
    void typedIdOfAPersonalAccount_isAPersonalAccount() {
        when(treasury.getAccountById(5)).thenReturn(TestAccounts.account(5, AccountType.PERSONAL, "Steve"));

        assertEquals(refused(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, "#5"), resolve("bus:#5"));
    }

    @ParameterizedTest
    @CsvSource({"GOVERNMENT, GOVERNMENT", "BUSINESS, BUSINESS", "SYSTEM, SYSTEM"})
    void untypedId_ofEachAccountType_resolves(AccountType type, AccountKind kind) {
        when(treasury.getAccountById(12)).thenReturn(TestAccounts.account(12, type, "Any"));

        assertEquals(Resolved.account(12, kind), resolve("#12"));
    }

    @Test
    void untypedId_personal_isRefused() {
        when(treasury.getAccountById(5)).thenReturn(TestAccounts.account(5, AccountType.PERSONAL, "Steve"));

        assertEquals(refused(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, "#5"), resolve("#5"));
    }

    @Test
    void untypedId_doesNotExist_isUnknown() {
        assertEquals(refused(MessageKeys.PARTY_UNKNOWN_ID, "#99"), resolve("#99"));
    }

    @Test
    void untypedId_archived_isRefused() {
        when(treasury.getAccountById(12))
                .thenReturn(TestAccounts.account(12, AccountType.GOVERNMENT, "Old").withArchived(true));

        assertEquals(refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, "#12"), resolve("#12"));
    }

    // --- A bare name: looked up as every accepted type ---

    @Test
    void bareName_onlyAPlayer_isThePlayer() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Steve", uuid);

        assertEquals(Resolved.player(uuid, "Steve"), resolve("Steve"));
    }

    @Test
    void bareName_onlyAGovernment_isTheGovernment() {
        when(treasury.getGovernmentAccountByName("Interior"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Interior"));

        assertEquals(Resolved.account(42, AccountKind.GOVERNMENT), resolve("Interior"));
    }

    @Test
    void bareName_onlyAFirm_isTheFirm() {
        firms.put("Acme", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme"));

        assertEquals(Resolved.account(7, AccountKind.BUSINESS), resolve(withBusiness, "Acme", null));
    }

    @Test
    void bareName_onlyAnOwnSystemAccount_isIt() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender))
                .thenReturn(List.of(TestAccounts.account(4, AccountType.SYSTEM, "Mint")));

        assertEquals(Resolved.account(4, AccountKind.SYSTEM), resolve(resolver, "Mint", sender));
    }

    @Test
    void bareName_onlyAGroup_isTheGroup() {
        Party.Group group = Party.group("mayors", 42, AccountKind.GOVERNMENT);
        when(backend.findGroupParty("mayors")).thenReturn(group);
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Mayors"));

        assertEquals(Resolved.group(group), resolve("mayors"));
    }

    @Test
    void bareName_playerAndGovernment_isAmbiguous() {
        stubOnlinePlayer("DCGovernmentOR", UUID.randomUUID());
        when(treasury.getGovernmentAccountByName("DCGovernmentOR"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "DCGovernmentOR"));

        assertEquals(ambiguous("DCGovernmentOR", "plr:DCGovernmentOR, gov:DCGovernmentOR"),
                resolve("DCGovernmentOR"));
    }

    @Test
    void bareName_firmAndGroup_isAmbiguous() {
        firms.put("Acme", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme"));
        when(backend.findGroupParty("Acme")).thenReturn(Party.group("acme", 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42)).thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Acme Group"));

        assertEquals(ambiguous("Acme", "bus:Acme, grp:Acme"),
                resolve(withBusiness, "Acme", null));
    }

    @Test
    void bareName_ambiguousWithASpace_offersQuotedForms() {
        firms.put("Acme Inc.", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme Inc."));
        when(treasury.getGovernmentAccountByName("Acme Inc."))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Acme Inc."));

        assertEquals(ambiguous("Acme Inc.", "gov:\"Acme Inc.\", bus:\"Acme Inc.\""),
                resolve(withBusiness, "\"Acme Inc.\"", null));
    }

    @Test
    void bareName_matchesNothing_isNotFound() {
        assertEquals(refused(MessageKeys.PARTY_NOT_FOUND, "Nobody"),
                resolve(withBusiness, "Nobody", UUID.randomUUID()));
    }

    @Test
    void bareName_archivedGovernment_isNoMatch() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Steve", uuid);
        when(treasury.getGovernmentAccountByName("Steve"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Steve").withArchived(true));

        assertEquals(Resolved.player(uuid, "Steve"), resolve("Steve"));
    }

    @Test
    void bareName_archivedFirmAccount_isNoMatch() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Acme", uuid);
        firms.put("Acme", 7);
        when(treasury.getAccountById(7))
                .thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme").withArchived(true));

        assertEquals(Resolved.player(uuid, "Acme"), resolve(withBusiness, "Acme", null));
    }

    private void mapGroup(String name, Account account) {
        when(backend.findGroupParty(name)).thenReturn(Party.group(name, 42, AccountKind.GOVERNMENT));
        when(treasury.getAccountById(42)).thenReturn(account);
    }

    @Test
    void bareName_groupThatCanNeverBeUsed_isNoMatch() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Mint", uuid);
        Account account = TestAccounts.account(42, AccountType.GOVERNMENT, "Mint");

        mapGroup("Mint", account.withArchived(true));
        assertEquals(Resolved.player(uuid, "Mint"), resolve("Mint"), "archived account");
        mapGroup("Mint", null);
        assertEquals(Resolved.player(uuid, "Mint"), resolve("Mint"), "account gone");
        mapGroup("Mint", TestAccounts.account(42, AccountType.BUSINESS, "Mint"));
        assertEquals(Resolved.player(uuid, "Mint"), resolve("Mint"), "account of another kind");
    }

    @Test
    void bareName_onlyAGroupThatCanNeverBeUsed_saysWhy() {
        mapGroup("Mint", TestAccounts.account(42, AccountType.GOVERNMENT, "Mint").withArchived(true));

        assertEquals(refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, "Mint"), resolve("Mint"));
    }

    /** The owner can lift the requirement, so picking the player would risk the wrong wallet. */
    @Test
    void bareName_playerAndAccountThatRequiresAuthorization_isAmbiguous() {
        stubOnlinePlayer("Vault", UUID.randomUUID());
        when(treasury.getGovernmentAccountByName("Vault"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Vault").withRequiresAuthorization(true));

        assertEquals(ambiguous("Vault", "plr:Vault, gov:Vault"), resolve("Vault"));
    }

    /** Either account can be named by its id, so picking the player would risk the wrong wallet. */
    @Test
    void bareName_playerAndTwoOwnAccounts_isAmbiguous() {
        UUID sender = UUID.randomUUID();
        stubOnlinePlayer("Mint", UUID.randomUUID());
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of(
                TestAccounts.account(3, AccountType.SYSTEM, "Mint"),
                TestAccounts.account(4, AccountType.SYSTEM, "Mint")));

        assertEquals(ambiguous("Mint", "plr:Mint, sys:Mint"), resolve(resolver, "Mint", sender));
    }

    @Test
    void bareName_matchThatRequiresAuthorization_isStillTheMatch() {
        when(treasury.getGovernmentAccountByName("Vault"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Vault").withRequiresAuthorization(true));

        assertEquals(refused(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, "Vault"), resolve("Vault"));
    }

    @Test
    void bareName_twoOwnAccountsOfOneType_isAmbiguousAmongThem() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of(
                TestAccounts.account(3, AccountType.SYSTEM, "Mint"),
                TestAccounts.account(4, AccountType.SYSTEM, "Mint")));

        assertEquals(refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, "Mint", PartyType.SYSTEM),
                resolve(resolver, "Mint", sender));
    }

    @Test
    void bareName_readsTheSendersAccountsOnce() {
        UUID sender = UUID.randomUUID();
        when(treasury.getAccountsByMember(sender)).thenReturn(List.of());

        // Without Business, both a business and a system name are searched among the sender's accounts.
        assertEquals(refused(MessageKeys.PARTY_NOT_FOUND, "Nobody"), resolve(resolver, "Nobody", sender));
        verify(treasury, Mockito.times(1)).getAccountsByMember(sender);
    }

    @Test
    void bareName_withSpace_isLookedUpWhole() {
        firms.put("Acme Inc.", 7);
        when(treasury.getAccountById(7)).thenReturn(TestAccounts.account(7, AccountType.BUSINESS, "Acme Inc."));

        assertEquals(Resolved.account(7, AccountKind.BUSINESS), resolve(withBusiness, "\"Acme Inc.\"", null));
    }

    // --- Only the accepted types ---

    @Test
    void bareName_underAccountsOnly_skipsPlayersAndGroups() {
        when(treasury.getGovernmentAccountByName("DCGovernmentOR"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "DCGovernmentOR"));

        assertEquals(Resolved.account(42, AccountKind.GOVERNMENT),
                resolver.resolve(name("DCGovernmentOR"), PartyType.ACCOUNTS, null));
        verify(server, never()).getPlayerExact(ArgumentMatchers.anyString());
        verifyNoInteractions(backend);
    }

    @Test
    void bareName_underAccountsOnly_onlyAPlayer_isNotFound() {
        assertEquals(refused(MessageKeys.PARTY_NOT_FOUND, "Steve"),
                resolver.resolve(name("Steve"), PartyType.ACCOUNTS, null));
    }

    @Test
    void playerPrefix_underAccountsOnly_needsAnAccount() {
        assertEquals(notAccepted("Steve", "gov:, bus:, sys:"),
                resolver.resolve(name("plr:Steve"), PartyType.ACCOUNTS, null));
    }

    @Test
    void groupPrefix_underAccountsOnly_needsAnAccount() {
        assertEquals(notAccepted("mayors", "gov:, bus:, sys:"),
                resolver.resolve(name("grp:mayors"), PartyType.ACCOUNTS, null));
    }

    @Test
    void untypedPersonalId_underAccountsOnly_isStillAPersonalAccount() {
        when(treasury.getAccountById(5)).thenReturn(TestAccounts.account(5, AccountType.PERSONAL, "Steve"));

        assertEquals(refused(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, "#5"),
                resolver.resolve(name("#5"), PartyType.ACCOUNTS, null));
    }

    @Test
    void governmentPrefix_underPlayersOnly_isNotAccepted() {
        assertEquals(notAccepted("Interior", "plr:"),
                resolver.resolve(name("gov:Interior"), PartyType.PLAYERS, null));
    }

    @Test
    void untypedAccountId_underPlayersOnly_isNotAccepted() {
        when(treasury.getAccountById(12)).thenReturn(TestAccounts.account(12, AccountType.GOVERNMENT, "Interior"));

        assertEquals(notAccepted("#12", "plr:"),
                resolver.resolve(name("#12"), PartyType.PLAYERS, null));
    }

    @Test
    void bareName_underPlayersOnly_isAPlayerOnly() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Interior", uuid);

        assertEquals(Resolved.player(uuid, "Interior"),
                resolver.resolve(name("Interior"), Set.of(PartyType.PLAYER), null));
        verifyNoInteractions(treasury, backend);
    }

    /** The name a resolution carries is what a page link repeats, so one lookup must find the party by it. */
    @Test
    void resolvedName_findsThePartyAgainByPrefix() {
        UUID uuid = UUID.randomUUID();
        stubOnlinePlayer("Steve", uuid);
        when(treasury.getGovernmentAccountByName("Interior"))
                .thenReturn(TestAccounts.account(42, AccountType.GOVERNMENT, "Interior"));
        Party.Group group = Party.group("city hall", 3, AccountKind.GOVERNMENT);
        when(backend.findGroupParty("city hall")).thenReturn(group);
        when(treasury.getAccountById(3)).thenReturn(TestAccounts.account(3, AccountType.GOVERNMENT, "City Hall"));

        assertEquals("plr:Steve", typedName(resolve("plr:Steve")));
        assertEquals("gov:#42", typedName(resolve("gov:Interior")));
        assertEquals("grp:\"city hall\"", typedName(resolve("grp:\"city hall\"")));
    }

    private static String typedName(PartyResolver.Resolution resolution) {
        return ((PartyResolver.Resolution.Resolved) resolution).name().typed();
    }
}
