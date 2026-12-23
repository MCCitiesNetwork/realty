package io.github.md5sha256.realty.command.util;

import com.google.common.util.concurrent.MoreExecutors;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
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
import org.bukkit.entity.Player;
import org.incendo.cloud.brigadier.suggestion.TooltipSuggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

class BuyingPartyTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final Party.Account ACME = Party.account(7, AccountKind.BUSINESS);

    private final PartyResolver resolver = Mockito.mock(PartyResolver.class);
    private final ActorContexts actors = Mockito.mock(ActorContexts.class);
    private final AccessNames names = Mockito.mock(AccessNames.class);
    private final PartyNames partyNames = Mockito.mock(PartyNames.class);
    private final Player steve = Mockito.mock(Player.class);
    private final WorldGuardRegion region = Mockito.mock(WorldGuardRegion.class);
    private final ExecutorService direct = MoreExecutors.newDirectExecutorService();
    private final AtomicReference<BuyingParty.Chosen> chosen = new AtomicReference<>();
    private BuyingParty buying;

    @BeforeEach
    void setUp() {
        Mockito.when(steve.getUniqueId()).thenReturn(STEVE);
        Mockito.when(partyNames.display(ACME)).thenReturn("Acme Inc.");
        Mockito.when(names.plainName(ACME)).thenReturn("Acme");
        buying = new BuyingParty(resolver, actors, SuggestionProvider.noSuggestions(),
                Mockito.mock(RealtyPaperApi.class), names, partyNames,
                new ExecutorState(direct, direct, direct), ShippedMessages.load());
    }

    private static ActorContext spending(Party... parties) {
        return new ActorContext(STEVE, Set.of(parties), Set.of(parties), false);
    }

    private void typedNames(PartyName name, Party party) {
        Mockito.when(resolver.resolve(name, PartyType.ALL, STEVE)).thenReturn(new Resolved(party, name));
    }

    private void acmeAs(ActorContext context) {
        typedNames(new PartyName.Typed(PartyType.BUSINESS, "Acme Inc."), ACME);
        Mockito.when(actors.forRegion(steve, false, region, ACME)).thenReturn(context);
    }

    private String onlyReply() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        Mockito.verify(steve).sendMessage(sent.capture());
        return PlainText.plain(sent.getValue());
    }

    @Test
    void withoutAName_thePlayerBuysForThemself() {
        Mockito.when(actors.forRegion(steve, false, region, Party.personal(STEVE))).thenReturn(spending());

        buying.resolve(steve, null, region, chosen::set);

        Assertions.assertEquals(new BuyingParty.Chosen(spending(), Party.personal(STEVE), null), chosen.get());
    }

    @Test
    void anAccountThePlayerMaySpendFor_isPassedOn_withTheNameToTypeAgain() {
        acmeAs(spending(ACME));

        buying.resolve(steve, "bus:\"Acme Inc.\"", region, chosen::set);

        Assertions.assertEquals(new BuyingParty.Chosen(spending(ACME), ACME, "bus:\"Acme Inc.\""), chosen.get());
        Mockito.verify(steve, Mockito.never()).sendMessage(ArgumentMatchers.any(Component.class));
    }

    @Test
    void anAccountThePlayerOnlyManages_isRefused() {
        acmeAs(new ActorContext(STEVE, Set.of(ACME), Set.of(), false));

        buying.resolve(steve, "bus:\"Acme Inc.\"", region, chosen::set);

        Assertions.assertNull(chosen.get());
        Assertions.assertTrue(onlyReply().endsWith("Only an authorizer of Acme Inc. can spend its money."), onlyReply());
    }

    @Test
    void oneself_isAccepted_andAnotherPlayerIsRefused() {
        typedNames(new PartyName.Typed(PartyType.PLAYER, "Steve"), Party.personal(STEVE));
        typedNames(new PartyName.Typed(PartyType.PLAYER, "Alex"), Party.personal(UUID.randomUUID()));
        Mockito.when(actors.forRegion(steve, false, region, Party.personal(STEVE))).thenReturn(spending());

        buying.resolve(steve, "plr:Steve", region, chosen::set);
        Assertions.assertEquals(Party.personal(STEVE), chosen.getAndSet(null).party());

        buying.resolve(steve, "plr:Alex", region, chosen::set);
        Assertions.assertNull(chosen.get());
        Assertions.assertTrue(onlyReply().endsWith("You cannot buy as another player."), onlyReply());
    }

    @Test
    void theHint_namesThePartyThePlayerMaySpendFor() {
        Party.Account other = Party.account(8, AccountKind.BUSINESS);
        Mockito.when(actors.of(steve, false, List.of(other, ACME))).thenReturn(spending(ACME));

        buying.sendHintOr(steve, List.of(other, ACME), Component.text("no record"));

        Assertions.assertTrue(onlyReply().endsWith(
                "You have none yourself, but Acme Inc. does. To act for it, add --as bus:#7."), onlyReply());
    }

    /** A firm's name alone means its default account, and the offer may be from another. */
    @Test
    void anAccount_isSuggestedByItsId_andTheTooltipSaysWhose() {
        TooltipSuggestion acme = Assertions.assertInstanceOf(TooltipSuggestion.class, buying.suggestion(ACME));

        Assertions.assertEquals("bus:#7", acme.suggestion());
        Assertions.assertEquals("Acme: Acme Inc.", acme.tooltip().getString());
        Assertions.assertEquals("grp:builders",
                buying.suggestion(Party.group("builders", 7, AccountKind.BUSINESS)).suggestion());
    }

    @Test
    void withNobodyToHintAt_theOrdinaryReplyIsSent() {
        Mockito.when(actors.of(steve, false, List.of(ACME))).thenReturn(spending());

        buying.sendHintOr(steve, List.of(ACME), Component.text("no record"));

        Assertions.assertEquals("no record", onlyReply());
    }

    @Test
    void aFailedLookup_isReported() {
        Mockito.when(actors.forRegion(steve, false, region, Party.personal(STEVE)))
                .thenThrow(new IllegalStateException("down"));

        buying.resolve(steve, null, region, chosen::set);

        Assertions.assertNull(chosen.get());
        Assertions.assertTrue(onlyReply().contains("down"), onlyReply());
    }
}
