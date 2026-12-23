package io.github.md5sha256.realty.command.util;

import com.google.common.util.concurrent.MoreExecutors;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyResolver.Resolution.Resolved;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

/** Whose offer a seller means. */
class OffererFinderTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID SELLER = UUID.randomUUID();
    private static final ActorContext RUNS_IT = ActorContext.player(SELLER, false);
    private static final Party ANNA = Party.personal(UUID.randomUUID());
    private static final Party NAMED_ACME = Party.personal(UUID.randomUUID());
    private static final Party.Account ACME = Party.account(7, AccountKind.BUSINESS);
    private static final Party.Account ACME_SAVINGS = Party.account(8, AccountKind.BUSINESS);

    private final RealtyPaperApi api = Mockito.mock(RealtyPaperApi.class);
    private final PartyResolver resolver = Mockito.mock(PartyResolver.class);
    private final ActorContexts actors = Mockito.mock(ActorContexts.class);
    private final Player seller = Mockito.mock(Player.class);
    private final AtomicReference<Party> found = new AtomicReference<>();
    private WorldGuardRegion region;
    private OffererFinder finder;

    @BeforeEach
    void setUp() {
        World world = Mockito.mock(World.class);
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        region = new WorldGuardRegion(new ProtectedCuboidRegion("plot", BlockVector3.ZERO, BlockVector3.ONE), world);
        Mockito.when(seller.getUniqueId()).thenReturn(SELLER);
        Mockito.when(actors.forRegion(seller, false, region)).thenReturn(RUNS_IT);
        AccessNames accessNames = Mockito.mock(AccessNames.class);
        Mockito.when(accessNames.plainName(ACME)).thenReturn("Acme");
        Mockito.when(accessNames.plainName(ACME_SAVINGS)).thenReturn("Acme");
        PartyNames partyNames = Mockito.mock(PartyNames.class);
        Mockito.when(partyNames.display(ANNA)).thenReturn("Anna");
        Mockito.when(partyNames.display(NAMED_ACME)).thenReturn("Acme");
        ExecutorService direct = MoreExecutors.newDirectExecutorService();
        ExecutorState executors = new ExecutorState(direct, direct, direct);
        BuyingParty buying = new BuyingParty(resolver, null, SuggestionProvider.noSuggestions(), api, accessNames,
                partyNames, executors, ShippedMessages.load());
        finder = new OffererFinder(api, resolver, actors, buying, accessNames, partyNames, executors, ShippedMessages.load());
    }

    private void offersFrom(Party... offerers) {
        Mockito.when(api.listOfferers("plot", WORLD_ID, RUNS_IT)).thenReturn(CompletableFuture.completedFuture(
                Arrays.stream(offerers).map(party -> new RealtyBackend.Placed(party, SELLER)).toList()));
    }

    private Party find(String typed) {
        found.set(null);
        finder.findThen(seller, region, typed, found::set);
        return found.get();
    }

    private String onlyReply() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        Mockito.verify(seller).sendMessage(sent.capture());
        return PlainText.plain(sent.getValue());
    }

    /** The server drops players who have been away for long from its list of names. */
    @Test
    void aPlayerWithAnOffer_isFoundWithoutAskingTheServerForTheName() {
        offersFrom(ANNA, ACME);

        Assertions.assertEquals(ANNA, find("anna"));
        Assertions.assertEquals(ANNA, find("plr:Anna"));
        Mockito.verifyNoInteractions(resolver);
    }

    @Test
    void aFirmsOtherAccount_isFoundByTheFirmsName() {
        offersFrom(ACME_SAVINGS);

        Assertions.assertEquals(ACME_SAVINGS, find("bus:Acme"));
        Assertions.assertEquals(ACME_SAVINGS, find("bus:#8"));
    }

    /** Accepting one offer deletes the others, so the wrong one must not be taken. */
    @Test
    void twoOffersFromOneFirm_areToldApartByAccount() {
        offersFrom(ACME, ACME_SAVINGS);

        Assertions.assertNull(find("bus:Acme"));
        Assertions.assertTrue(onlyReply().endsWith(
                "Acme could mean more than one party: bus:#7, bus:#8. Write one of them."), onlyReply());
        Assertions.assertEquals(ACME_SAVINGS, find("bus:#8"));
    }

    /** Anyone can found a firm named like the player a seller is dealing with. */
    @Test
    void aBareName_neverTakesTheOfferOfAnAccountOrGroup() {
        offersFrom(ACME_SAVINGS);
        Assertions.assertNull(find("Acme"));
        Assertions.assertTrue(onlyReply().endsWith("No player named Acme has an offer here, but an account or a group"
                + " does. To answer that offer, write bus:#8."), onlyReply());

        offersFrom(Party.group("acme", 7, AccountKind.BUSINESS));
        Assertions.assertNull(find("Acme"));
        Mockito.verifyNoInteractions(resolver);
    }

    @Test
    void aPlayerAndAFirmOfOneName_areToldApartByWhatTheReplySaysToWrite() {
        offersFrom(NAMED_ACME, ACME);

        Assertions.assertNull(find("Acme"));
        Assertions.assertTrue(onlyReply().contains("plr:Acme, bus:#7"), onlyReply());
        Assertions.assertEquals(NAMED_ACME, find("plr:Acme"));
        Assertions.assertEquals(ACME, find("bus:#7"));
    }

    @Test
    void aBareNameWithoutAnOffer_isResolvedAsAPlayerOnly() {
        offersFrom(ACME);
        Mockito.when(resolver.resolve(new PartyName.Bare("Steve"), PartyType.PLAYERS, SELLER))
                .thenReturn(Resolved.player(SELLER, "Steve"));

        Assertions.assertEquals(Party.personal(SELLER), find("Steve"));
    }

    @Test
    void aPrefixedNameWithoutAnOffer_isResolvedAsUsual() {
        offersFrom(ANNA);
        Mockito.when(resolver.resolve(new PartyName.TypedId(PartyType.BUSINESS, 7), PartyType.ALL, SELLER))
                .thenReturn(new Resolved(ACME, new PartyName.TypedId(PartyType.BUSINESS, 7)));

        Assertions.assertEquals(ACME, find("bus:#7"));
    }

    @Test
    void offersThatCannotBeRead_areReported() {
        Mockito.when(api.listOfferers("plot", WORLD_ID, RUNS_IT))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("down")));

        Assertions.assertNull(find("Anna"));
        Assertions.assertTrue(onlyReply().contains("down"), onlyReply());
    }
}
