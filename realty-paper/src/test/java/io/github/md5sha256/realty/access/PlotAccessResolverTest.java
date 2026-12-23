package io.github.md5sha256.realty.access;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.party.FirmStaff;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyResolver;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

class PlotAccessResolverTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final Party.Account ACME = new Party.Account(12, AccountKind.BUSINESS);
    private static final FirmStaff.Result ACME_STAFF =
            new FirmStaff.Result.Staff(3, false, STEVE, Map.of(STEVE, "Architect"), "Acme");

    private final Server server = Mockito.mock(Server.class);
    private final TreasuryApi treasury = Mockito.mock(TreasuryApi.class);
    private final RealtyBackend backend = Mockito.mock(RealtyBackend.class);
    private FirmStaff.Result staff = ACME_STAFF;
    private boolean businessRuns = true;
    private final Map<UUID, String> playersKnownAs = new HashMap<>(Map.of(ANNA, "Anna"));
    private PlotAccessResolver resolver;
    private WorldGuardRegion region;

    @BeforeEach
    void setUp() {
        FirmLookup firms = () -> businessRuns
                ? Optional.of(name -> name.equalsIgnoreCase("Acme") ? OptionalInt.of(12) : OptionalInt.empty())
                : Optional.empty();
        FirmStaff firmStaff = new FirmStaff() {
            @Override
            public @NotNull Result forAccount(int accountId) {
                return businessRuns ? staff : new Result.Unavailable("stopped");
            }

            @Override
            public @NotNull Optional<Set<String>> roles(int firmId) {
                return businessRuns ? Optional.of(Set.of("Proprietor", "Architect")) : Optional.empty();
            }
        };
        Mockito.when(treasury.getAccountById(12))
                .thenReturn(TestAccounts.account(12, AccountType.BUSINESS, "Acme Corporate Account"));
        resolver = new PlotAccessResolver(new PartyResolver(server, treasury, backend, firms,
                HoldingAccount.none("none")), firms, firmStaff, backend,
                player -> playersKnownAs.getOrDefault(player, player.toString()),
                accountId -> accountId == 7 ? "Interior" : "#" + accountId);
        World world = Mockito.mock(World.class);
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        region = new WorldGuardRegion(new ProtectedCuboidRegion("plot", BlockVector3.ZERO, BlockVector3.ONE), world);
        stored();
    }

    private void stored(PlotAccessEntity... entries) {
        Mockito.when(backend.plotAccess("plot", WORLD_ID))
                .thenReturn(new RealtyBackend.PlotAccessState(null, List.of(entries), Set.of()));
    }

    private static PlotAccessEntity entry(int accountId, AccountKind kind, String role) {
        return new PlotAccessEntity(1, 1, accountId, kind, role, null, LocalDateTime.now());
    }

    private AccessTarget toAdd(String typed) {
        return resolver.toAdd(name(typed), null);
    }

    private AccessTarget toRemove(String typed) {
        return resolver.toRemove(name(typed), region, Set.of(ANNA), null);
    }

    private static PlotAccessName name(String typed) {
        return Assertions.assertInstanceOf(PlotAccessName.Parsed.Ok.class, PlotAccessName.parse(typed)).name();
    }

    private static void assertRefused(String key, AccessTarget target) {
        Assertions.assertEquals(key,
                Assertions.assertInstanceOf(AccessTarget.Refused.class, target).refusal().messageKey());
    }

    private void steveIsOnline() {
        Player player = Mockito.mock(Player.class);
        Mockito.when(player.getUniqueId()).thenReturn(STEVE);
        Mockito.when(server.getPlayerExact("Steve")).thenReturn(player);
    }

    @Test
    void aFirm_isAnEntryForEveryoneNamedAsBusinessNamesIt() {
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "", "Acme"), toAdd("bus:acme"));
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "", "Acme"), toAdd("bus:#12"));
    }

    /** A firm can take the name of a player who has been away for long. */
    @Test
    void aNameWithoutAPrefix_neverLetsInAFirm() {
        AccessTarget.Refused refused = Assertions.assertInstanceOf(AccessTarget.Refused.class, toAdd("Acme"));

        Assertions.assertEquals(MessageKeys.ACCESS_NAME_NEEDS_PREFIX, refused.refusal().messageKey());
        Assertions.assertEquals(Map.of(PartyPlaceholders.EXAMPLE, "bus:Acme"), refused.refusal().placeholders());
    }

    @Test
    void aRoleInAnotherCase_isWrittenAsTheFirmWritesIt() {
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "Architect", "Acme"), toAdd("bus:Acme/aRCHITECT"));
    }

    @Test
    void aRoleTheFirmLacks_isRefused() {
        AccessTarget.Refused refused = Assertions.assertInstanceOf(AccessTarget.Refused.class, toAdd("bus:Acme/Cook"));

        Assertions.assertEquals(MessageKeys.ACCESS_UNKNOWN_ROLE, refused.refusal().messageKey());
        Assertions.assertEquals(Map.of(PartyPlaceholders.FIRM, "Acme", PartyPlaceholders.ROLE, "Cook"),
                refused.refusal().placeholders());
    }

    @Test
    void anUnmappedGroup_needsItsPrefix() {
        Assertions.assertEquals(new AccessTarget.Group("builders"), toAdd("grp:builders"));
        assertRefused(MessageKeys.PARTY_NOT_FOUND, toAdd("builders"));
        Mockito.when(backend.findGroupParty("builders")).thenReturn(Party.group("builders", 12, AccountKind.BUSINESS));
        assertRefused(MessageKeys.ACCESS_NAME_NEEDS_PREFIX, toAdd("builders"));
    }

    @Test
    void aGovernmentAccount_isAnEntryForEveryone() {
        Mockito.when(treasury.getGovernmentAccountByName("Interior"))
                .thenReturn(TestAccounts.account(7, AccountType.GOVERNMENT, "Interior"));

        Assertions.assertEquals(new AccessTarget.Entry(new Party.Account(7, AccountKind.GOVERNMENT), "", "Interior"),
                toAdd("gov:Interior"));
    }

    @Test
    void aSystemAccountAndAnUnknownPlayer_areRefused() {
        assertRefused(MessageKeys.PARTY_NOT_ACCEPTED, toAdd("sys:#12"));
        assertRefused(MessageKeys.PARTY_PLAYER_NOT_FOUND, toAdd("plr:Nobody"));
    }

    @Test
    void aPlayer_isNamedAsTyped() {
        steveIsOnline();
        Assertions.assertEquals(new AccessTarget.Player(STEVE, "Steve"), toAdd("Steve"));
    }

    @Test
    void aNameThatIsBothAPlayerAndAFirm_isRefusedWithTheChoices() {
        Player player = Mockito.mock(Player.class);
        Mockito.when(player.getUniqueId()).thenReturn(STEVE);
        Mockito.when(server.getPlayerExact("Acme")).thenReturn(player);

        assertRefused(MessageKeys.PARTY_AMBIGUOUS_NAME, toAdd("Acme"));
    }

    @Test
    void withoutBusiness_aFirmCannotBeAdded() {
        businessRuns = false;

        assertRefused(MessageKeys.ACCESS_BUSINESS_REQUIRED, toAdd("bus:Acme"));
        assertRefused(MessageKeys.ACCESS_BUSINESS_REQUIRED, toAdd("bus:#12"));
    }

    @Test
    void anAccountWithNoOpenFirm_cannotBeAdded() {
        staff = new FirmStaff.Result.NoFirm();
        assertRefused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, toAdd("bus:#12"));
        staff = new FirmStaff.Result.Staff(3, true, STEVE, Map.of(), "Acme");
        assertRefused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, toAdd("bus:#12"));
    }

    @Test
    void removing_needsNeitherTheRoleNorBusiness() {
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "Cook", "Acme"), toRemove("bus:Acme/Cook"),
                "the firm may have deleted the role since");
        businessRuns = false;
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "Cook", "#12"), toRemove("bus:#12/Cook"));
    }

    /** Such an account can pay nothing, which does not matter for taking its people off a plot. */
    @Test
    void removing_findsAStoredEntryWhoseAccountIsArchived() {
        Account interior = TestAccounts.account(7, AccountType.GOVERNMENT, "Interior").withArchived(true);
        Mockito.when(treasury.getAccountById(7)).thenReturn(interior);
        Mockito.when(treasury.getGovernmentAccountByName("Interior")).thenReturn(interior);
        assertRefused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, toRemove("gov:#7"));

        stored(entry(7, AccountKind.GOVERNMENT, ""), entry(12, AccountKind.BUSINESS, "Architect"));
        AccessTarget stored = new AccessTarget.Entry(new Party.Account(7, AccountKind.GOVERNMENT), "", "Interior");
        for (String typed : List.of("gov:Interior", "gov:#7", "#7", "interior")) {
            Assertions.assertEquals(stored, toRemove(typed), typed);
        }
        assertRefused(MessageKeys.PARTY_TYPE_MISMATCH, toRemove("bus:#7"));
    }

    @Test
    void removingARole_isWrittenAsItWasStored() {
        stored(entry(12, AccountKind.BUSINESS, "Architect"), entry(12, AccountKind.BUSINESS, ""));

        Assertions.assertEquals(new AccessTarget.Entry(ACME, "Architect", "Acme"), toRemove("bus:acme/architect"));
        Assertions.assertEquals(new AccessTarget.Entry(ACME, "", "Acme"), toRemove("bus:Acme"));
    }

    @Test
    void removingANameThatFitsTwo_isRefusedWithTheChoices() {
        staff = new FirmStaff.Result.Staff(3, false, STEVE, Map.of(), "Anna");
        stored(entry(12, AccountKind.BUSINESS, ""));

        AccessTarget.Refused refused = Assertions.assertInstanceOf(AccessTarget.Refused.class, toRemove("Anna"));

        Assertions.assertEquals(MessageKeys.PARTY_AMBIGUOUS_NAME, refused.refusal().messageKey());
        Assertions.assertEquals(Map.of(PartyPlaceholders.CHOICES, "bus:#12, plr:Anna"),
                refused.refusal().placeholders());
        Assertions.assertEquals(new AccessTarget.Player(ANNA, "Anna"), toRemove("plr:Anna"));
    }

    /** The server drops players who have been away for long from its list of names. */
    @Test
    void removing_findsAMemberTheServerNoLongerKnowsByName() {
        assertRefused(MessageKeys.PARTY_PLAYER_NOT_FOUND, toAdd("plr:Anna"));

        Assertions.assertEquals(new AccessTarget.Player(ANNA, "Anna"), toRemove("plr:anna"));
        Assertions.assertEquals(new AccessTarget.Player(ANNA, "Anna"), toRemove("Anna"));
    }

    /** Both are known as Anna: one of them has changed her name since. */
    @Test
    void removing_twoMembersOfOneName_isRefusedWithTheirIds() {
        List<UUID> annas = List.of(ANNA, UUID.randomUUID());
        playersKnownAs.put(annas.get(1), "ANNA");
        AccessTarget.Refused refused = Assertions.assertInstanceOf(AccessTarget.Refused.class,
                resolver.toRemove(name("plr:Anna"), region, new LinkedHashSet<>(annas), null));

        Assertions.assertEquals(MessageKeys.PARTY_AMBIGUOUS_NAME, refused.refusal().messageKey());
        Assertions.assertEquals("plr:" + annas.get(0) + ", plr:" + annas.get(1),
                refused.refusal().placeholders().get(PartyPlaceholders.CHOICES));
        Assertions.assertEquals(new AccessTarget.Player(annas.get(1), "ANNA"),
                resolver.toRemove(name("plr:" + annas.get(1)), region, new LinkedHashSet<>(annas), null));
    }

    /** With a dotless i, which Java's own comparison takes for an i. */
    @Test
    void removing_doesNotTakeALookalikeName() {
        staff = new FirmStaff.Result.Staff(3, false, STEVE, Map.of(), "K\u0131wi");
        stored(entry(12, AccountKind.BUSINESS, ""));

        assertRefused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, toRemove("bus:Kiwi"));
        Assertions.assertInstanceOf(AccessTarget.Entry.class, toRemove("bus:K\u0131WI"));
    }
}
