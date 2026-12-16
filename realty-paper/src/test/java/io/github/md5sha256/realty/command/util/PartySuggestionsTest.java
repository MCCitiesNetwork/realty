package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.util.MutableClock;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static io.github.md5sha256.realty.economy.TestAccounts.account;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
        suggestions = new PartySuggestions(server, treasury, backend, counting, clock);
    }

    private static List<String> texts(Iterable<? extends Suggestion> suggestions) {
        List<String> texts = new ArrayList<>();
        suggestions.forEach(suggestion -> texts.add(suggestion.suggestion()));
        return texts;
    }

    private void sentBySteve() {
        when(ctx.sender()).thenReturn(source);
        when(source.source()).thenReturn(steve);
        when(steve.getUniqueId()).thenReturn(senderId);
    }

    @Test
    void accounts_areBareAndPrefixed() {
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                account(1, AccountType.GOVERNMENT, "Interior"),
                account(2, AccountType.BUSINESS, "Acme Inc."),
                account(3, AccountType.SYSTEM, " "),
                account(4, AccountType.PERSONAL, "Steve"),
                account(5, AccountType.GOVERNMENT, "Old").withArchived(true)));

        assertEquals(List.of("Interior", "gov:Interior", "\"Acme Inc.\"", "bus:\"Acme Inc.\"", "sys:#3"),
                texts(suggestions.accountsOf(senderId).join()));
    }

    @Test
    void groups_areBareAndPrefixed() {
        when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0),
                new GroupMapping(Party.group("city hall", 2, AccountKind.GOVERNMENT), 0)));

        assertEquals(List.of("mayors", "grp:mayors", "\"city hall\"", "grp:\"city hall\""),
                texts(suggestions.mappedGroups().join()));
    }

    @Test
    void combined_dropsADuplicateName() {
        List<Suggestion> players = List.of(Suggestion.suggestion("Steve"));
        List<Suggestion> accounts = List.of(Suggestion.suggestion("Steve"), Suggestion.suggestion("gov:Steve"));

        assertEquals(List.of("Steve", "gov:Steve"), texts(PartySuggestions.combined(players, accounts)));
    }

    @Test
    void parties_arePlayersThenAccountsThenGroups() {
        sentBySteve();
        when(steve.getName()).thenReturn("Steve");
        doReturn(List.of(steve)).when(server).getOnlinePlayers();
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(account(1, AccountType.GOVERNMENT, "Interior")));
        when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0)));

        assertEquals(List.of("Steve", "Interior", "gov:Interior", "mayors", "grp:mayors"),
                texts(suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void aFailedLookup_stillOffersTheRest() {
        sentBySteve();
        when(steve.getName()).thenReturn("Steve");
        doReturn(List.of(steve)).when(server).getOnlinePlayers();
        when(treasury.getAccountsByMember(senderId)).thenThrow(new IllegalStateException("down"));
        when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0)));

        assertEquals(List.of("Steve", "mayors", "grp:mayors"),
                texts(suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void eachSendersAccounts_areReadOnceWhileFresh() {
        sentBySteve();
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of());

        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        clock.advance(PartySuggestions.TTL.minus(Duration.ofMillis(1)));
        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        verify(treasury, times(1)).getAccountsByMember(senderId);

        clock.advance(Duration.ofMillis(1));
        suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join();
        verify(treasury, times(2)).getAccountsByMember(senderId);
    }

    @Test
    void groups_areReadOnceWhileFresh() {
        when(backend.listGroupMappings()).thenReturn(List.of());

        suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join();
        suggestions.groups().suggestionsFuture(ctx, CommandInput.empty()).join();

        verify(backend, times(1)).listGroupMappings();
    }

    @Test
    void parties_readEachOnce_thenAnswerFromTheCache() {
        sentBySteve();
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of());
        when(backend.listGroupMappings()).thenReturn(List.of());

        suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join();
        assertEquals(2, tasks.get(), "one read of the accounts and one of the groups");

        suggestions.parties().suggestionsFuture(ctx, CommandInput.empty()).join();
        assertEquals(2, tasks.get(), "a fresh answer is given without the lookup executor");
    }

    @Test
    void requestsWhileAReadIsInProgress_shareIt() {
        List<Runnable> queued = new ArrayList<>();
        PartySuggestions queuing = new PartySuggestions(server, treasury, backend, queued::add, clock);
        sentBySteve();
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(account(1, AccountType.GOVERNMENT, "Interior")));

        var first = queuing.accounts().suggestionsFuture(ctx, CommandInput.empty());
        var second = queuing.accounts().suggestionsFuture(ctx, CommandInput.empty());
        assertEquals(1, queued.size(), "the second request waits for the read the first started");

        queued.forEach(Runnable::run);
        assertEquals(List.of("Interior", "gov:Interior"), texts(first.join()));
        assertEquals(List.of("Interior", "gov:Interior"), texts(second.join()));
        verify(treasury, times(1)).getAccountsByMember(senderId);
    }

    @Test
    void aFailedRead_isNotKept() {
        sentBySteve();
        when(treasury.getAccountsByMember(senderId))
                .thenThrow(new IllegalStateException("down"))
                .thenReturn(List.of(account(1, AccountType.GOVERNMENT, "Interior")));

        assertEquals(List.of(), texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
        assertEquals(List.of("Interior", "gov:Interior"),
                texts(suggestions.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }

    @Test
    void withoutTreasury_onlyPlayers() {
        when(steve.getName()).thenReturn("Steve");
        doReturn(List.of(steve)).when(server).getOnlinePlayers();
        PartySuggestions noTreasury = new PartySuggestions(server, null, backend, counting, clock);

        assertEquals(List.of("Steve"), texts(noTreasury.parties().suggestionsFuture(ctx, CommandInput.empty()).join()));
        assertEquals(List.of(), texts(noTreasury.accounts().suggestionsFuture(ctx, CommandInput.empty()).join()));
    }
}
