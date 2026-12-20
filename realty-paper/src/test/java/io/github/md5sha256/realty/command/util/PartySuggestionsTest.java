package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.util.MutableClock;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.AccountMember;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.incendo.cloud.brigadier.suggestion.TooltipSuggestion;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

@ExtendWith(MockitoExtension.class)
class PartySuggestionsTest {

    /** Runs each task on the calling thread, and counts them. */
    private final AtomicInteger tasks = new AtomicInteger();
    private final Executor counting = command -> {
        tasks.incrementAndGet();
        command.run();
    };

    @Mock
    private Server server;

    @Mock
    private TreasuryApi treasury;

    @Mock
    private RealtyBackend backend;

    @Mock
    private Player steve;

    @Mock
    private CommandContext<Source> ctx;

    @Mock
    private Source source;

    private final UUID senderId = UUID.randomUUID();
    private final MutableClock clock = new MutableClock();
    private PartySuggestions suggestions;

    @BeforeEach
    void setUp() {
        suggestions = new PartySuggestions(server, treasury, FirmLookup.NONE, backend, counting, clock);
    }

    private static List<String> texts(Iterable<? extends Suggestion> suggestions) {
        List<String> texts = new ArrayList<>();
        suggestions.forEach(suggestion -> texts.add(suggestion.suggestion()));
        return texts;
    }

    private void sentBySteve() {
        Mockito.when(ctx.sender()).thenReturn(source);
        Mockito.when(source.source()).thenReturn(steve);
        Mockito.when(steve.getUniqueId()).thenReturn(senderId);
    }

    @Test
    void accounts_areBareAndPrefixed() {
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                TestAccounts.account(1, AccountType.GOVERNMENT, "Interior"),
                TestAccounts.account(2, AccountType.BUSINESS, "Acme Inc."),
                TestAccounts.account(3, AccountType.SYSTEM, " "),
                TestAccounts.account(4, AccountType.PERSONAL, "Steve"),
                TestAccounts.account(5, AccountType.GOVERNMENT, "Old").withArchived(true),
                // Realty is never the authorizer such an account's payments need, so it cannot be a party.
                TestAccounts.account(6, AccountType.GOVERNMENT, "Vault").withRequiresAuthorization(true)));

        Assertions.assertEquals(List.of("Interior", "gov:Interior", "\"Acme Inc.\"", "bus:\"Acme Inc.\"", "sys:#3"),
                texts(suggestions.accountsOf(senderId).join()));
    }

    @Test
    void withBusiness_aBusinessAccount_isOfferedByItsId_withItsNameAsTheTooltip() {
        // Business finds a firm by the firm's name, which is not its account's: Business names the
        // account "<firm> Corporate Account". Only the id names the account.
        FirmLookup business = () -> Optional.of(firmName -> OptionalInt.empty());
        PartySuggestions withBusiness = new PartySuggestions(server, treasury, business, backend, counting, clock);
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                TestAccounts.account(1, AccountType.GOVERNMENT, "Interior"),
                TestAccounts.account(2, AccountType.BUSINESS, "Acme Corporate Account")));

        List<Suggestion> offered = withBusiness.accountsOf(senderId).join();

        Assertions.assertEquals(List.of("Interior", "gov:Interior", "bus:#2"), texts(offered));
        TooltipSuggestion business2 = Assertions.assertInstanceOf(TooltipSuggestion.class, offered.get(2));
        Assertions.assertEquals("Acme Corporate Account", business2.tooltip().getString());
    }

    @Test
    void groups_areBareAndPrefixed() {
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0),
                new GroupMapping(Party.group("city hall", 2, AccountKind.GOVERNMENT), 0)));

        Assertions.assertEquals(List.of("mayors", "grp:mayors", "\"city hall\"", "grp:\"city hall\""),
                texts(suggestions.mappedGroups().join()));
    }

    @Test
    void groups_forAGroupNameArgument_areTheNamesAlone() {
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0),
                new GroupMapping(Party.group("city hall", 2, AccountKind.GOVERNMENT), 0)));

        Assertions.assertEquals(List.of("mayors", "city hall"),
                texts(suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void groupNamesAndPartyGroups_shareOneRead() {
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of());

        suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join();
        suggestions.mappedGroups().join();

        Mockito.verify(backend, Mockito.times(1)).listGroupMappings();
    }

    private Player online(String name) {
        Player player = Mockito.mock(Player.class);
        Mockito.lenient().when(player.getName()).thenReturn(name);
        return player;
    }

    @Test
    void parties_leaveOutAPlayerTheSenderCannotSee() {
        sentBySteve();
        Player seen = online("Alex");
        Player vanished = online("Admin");
        Mockito.when(steve.canSee(seen)).thenReturn(true);
        Mockito.when(steve.canSee(vanished)).thenReturn(false);
        Mockito.doReturn(List.of(seen, vanished)).when(server).getOnlinePlayers();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of());
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of());

        Assertions.assertEquals(List.of("Alex"),
                texts(suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void groups_areThoseThatStartWithTheTypedText_atMostTheLimit() {
        List<GroupMapping> mappings = new ArrayList<>();
        mappings.add(new GroupMapping(Party.group("police", 1, AccountKind.GOVERNMENT), 0));
        for (int i = 0; i <= PartySuggestions.LIMIT; i++) {
            mappings.add(new GroupMapping(Party.group("mayors" + i, 1, AccountKind.GOVERNMENT), 0));
        }
        Mockito.when(backend.listGroupMappings()).thenReturn(mappings);

        Assertions.assertEquals(List.of("police"),
                texts(suggestions.groups().suggestionsFuture(ctx, CommandInput.of("POL")).join()));
        Assertions.assertEquals(PartySuggestions.LIMIT,
                texts(suggestions.groups().suggestionsFuture(ctx, CommandInput.of("may")).join()).size());
    }

    @Test
    void accounts_matchAQuotedNameTypedPastItsSpace() {
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                TestAccounts.account(1, AccountType.GOVERNMENT, "City Hall"),
                TestAccounts.account(2, AccountType.GOVERNMENT, "Interior")));

        Assertions.assertEquals(List.of("\"City Hall\""),
                texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.of("\"City H")).join()));
        Assertions.assertEquals(List.of("gov:\"City Hall\""),
                texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.of("gov:\"City H")).join()));
    }

    @Test
    void combined_dropsADuplicateName() {
        List<Suggestion> players = List.of(Suggestion.suggestion("Steve"));
        List<Suggestion> accounts = List.of(Suggestion.suggestion("Steve"), Suggestion.suggestion("gov:Steve"));

        Assertions.assertEquals(List.of("Steve", "gov:Steve"), texts(PartySuggestions.combined(players, accounts)));
    }

    @Test
    void parties_arePlayersThenAccountsThenGroups() {
        sentBySteve();
        Mockito.when(steve.getName()).thenReturn("Steve");
        Mockito.when(steve.canSee(steve)).thenReturn(true);
        Mockito.doReturn(List.of(steve)).when(server).getOnlinePlayers();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Interior")));
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0)));

        Assertions.assertEquals(List.of("Steve", "Interior", "gov:Interior", "mayors", "grp:mayors"),
                texts(suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void aFailedLookup_stillOffersTheRest() {
        sentBySteve();
        Mockito.when(steve.getName()).thenReturn("Steve");
        Mockito.when(steve.canSee(steve)).thenReturn(true);
        Mockito.doReturn(List.of(steve)).when(server).getOnlinePlayers();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenThrow(new IllegalStateException("down"));
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0)));

        Assertions.assertEquals(List.of("Steve", "mayors", "grp:mayors"),
                texts(suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void eachSendersAccounts_areReadOnceWhileFresh() {
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of());

        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        clock.advance(PartySuggestions.TTL.minus(Duration.ofMillis(1)));
        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        Mockito.verify(treasury, Mockito.times(1)).getAccountsByMember(senderId);

        clock.advance(Duration.ofMillis(1));
        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        Mockito.verify(treasury, Mockito.times(2)).getAccountsByMember(senderId);
    }

    @Test
    void spendable_areTheAccountsAndGroupsThePlayerIsAnAuthorizerOf() {
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                TestAccounts.account(1, AccountType.GOVERNMENT, "Interior"),
                TestAccounts.account(2, AccountType.GOVERNMENT, "Police")));
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0),
                new GroupMapping(Party.group("cadets", 2, AccountKind.GOVERNMENT), 0)));
        AccountMember authorizer = Mockito.mock(AccountMember.class);
        Mockito.when(authorizer.getMemberUuid()).thenReturn(senderId);
        Mockito.when(treasury.getAuthorizers(1)).thenReturn(List.of(authorizer));
        Mockito.when(treasury.getAuthorizers(2)).thenReturn(List.of());

        Assertions.assertEquals(List.of("Interior", "gov:Interior", "mayors", "grp:mayors"),
                texts(suggestions.spendable().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void groups_areReadOnceWhileFresh() {
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of());

        suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join();
        suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join();

        Mockito.verify(backend, Mockito.times(1)).listGroupMappings();
    }

    @Test
    void parties_readEachOnce_thenAnswerFromTheCache() {
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of());
        Mockito.when(backend.listGroupMappings()).thenReturn(List.of());

        suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join();
        Assertions.assertEquals(2, tasks.get(), "one read of the accounts and one of the groups");

        suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join();
        Assertions.assertEquals(2, tasks.get(), "a fresh answer is given without the lookup executor");
    }

    @Test
    void requestsWhileAReadIsInProgress_shareIt() {
        List<Runnable> queued = new ArrayList<>();
        PartySuggestions queuing = new PartySuggestions(server, treasury, FirmLookup.NONE, backend, queued::add, clock);
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Interior")));

        CompletableFuture<? extends Iterable<? extends Suggestion>> first = queuing.accounts().suggestionsFuture(ctx, CommandInput.empty());
        CompletableFuture<? extends Iterable<? extends Suggestion>> second = queuing.accounts().suggestionsFuture(ctx, CommandInput.empty());
        Assertions.assertEquals(1, queued.size(), "the second request waits for the read the first started");

        queued.forEach(Runnable::run);
        Assertions.assertEquals(List.of("Interior", "gov:Interior"), texts(first.join()));
        Assertions.assertEquals(List.of("Interior", "gov:Interior"), texts(second.join()));
        Mockito.verify(treasury, Mockito.times(1)).getAccountsByMember(senderId);
    }

    @Test
    void aFailedRead_isNotKept() {
        sentBySteve();
        Mockito.when(treasury.getAccountsByMember(senderId))
                .thenThrow(new IllegalStateException("down"))
                .thenReturn(List.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Interior")));

        Assertions.assertEquals(List.of(), texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
        Assertions.assertEquals(List.of("Interior", "gov:Interior"),
                texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void withoutTreasury_onlyPlayers() {
        Mockito.when(ctx.sender()).thenReturn(source);
        Mockito.when(source.source()).thenReturn(steve);
        Mockito.when(steve.canSee(steve)).thenReturn(true);
        Mockito.when(steve.getName()).thenReturn("Steve");
        Mockito.doReturn(List.of(steve)).when(server).getOnlinePlayers();
        PartySuggestions noTreasury = new PartySuggestions(server, null, FirmLookup.NONE, backend, counting, clock);

        Assertions.assertEquals(List.of("Steve"), texts(noTreasury.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
        Assertions.assertEquals(List.of(), texts(noTreasury.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }
}
