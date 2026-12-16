package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.DefaultParties;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PartyArgumentsTest {

    private static final Party GOV_SECURITY = Party.account(42, AccountKind.GOVERNMENT);
    private static final Party DEFAULT_LANDLORD = Party.account(7, AccountKind.GOVERNMENT);

    /** Runs every task on the calling thread, so the tests see the result at once. */
    private static final class DirectExecutor extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() {}
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    }

    private static final ExecutorService DIRECT = new DirectExecutor();
    private static final ExecutorState EXECUTORS = new ExecutorState(DIRECT, DIRECT, DIRECT);

    private final PartyResolver resolver = mock(PartyResolver.class);
    private final CommandSender sender = mock(CommandSender.class);
    // A key with no text renders as the key itself.
    private final MessageContainer messages = new MessageContainer();
    private final AtomicReference<Party> resolved = new AtomicReference<>();

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private String onlyMessageSent() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(sender).sendMessage(sent.capture());
        return plain(sent.getValue());
    }

    private void resolveOrDefault(String typed, Party fallback) {
        PartyArguments.resolveOrDefault(resolver, EXECUTORS, messages, sender, "landlord", typed, fallback,
                resolved::set);
    }

    private static Account account(int id, AccountType type, String displayName) {
        return Account.builder().accountId(id).accountType(type).displayName(displayName).build();
    }

    // --- resolveOrDefault and resolveThen ---

    @Test
    void aName_resolvesTheNamedParty() {
        when(resolver.resolve(new PartyName(PartyType.GOVERNMENT, "GovSecurity", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV_SECURITY));
        resolveOrDefault("gov:GovSecurity", DEFAULT_LANDLORD);
        assertEquals(GOV_SECURITY, resolved.get());
        verify(sender, never()).sendMessage(any(Component.class));
    }

    @Test
    void aQuotedName_resolvesTheWholeName() {
        when(resolver.resolve(new PartyName(null, "Acme Inc.", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV_SECURITY));
        resolveOrDefault("\"Acme Inc.\"", DEFAULT_LANDLORD);
        assertEquals(GOV_SECURITY, resolved.get());
    }

    @Test
    void anInvalidName_isRefusedBeforeAnyLookup() {
        resolveOrDefault("x:foo", DEFAULT_LANDLORD);
        assertNull(resolved.get());
        assertEquals(MessageKeys.PARTY_UNKNOWN_PREFIX, onlyMessageSent());
        verifyNoInteractions(resolver);
    }

    @Test
    void resolveThen_passesTheAcceptedTypes() {
        when(resolver.resolve(new PartyName(null, "Interior", null), PartyType.ACCOUNTS, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV_SECURITY));
        PartyArguments.resolveThen(resolver, EXECUTORS, messages, sender, "Interior", PartyType.ACCOUNTS,
                resolved::set);
        assertEquals(GOV_SECURITY, resolved.get());
    }

    @Test
    void aRefusal_isSentToTheSender() {
        when(resolver.resolve(new PartyName(null, "Nobody", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Refused(MessageKeys.PARTY_NOT_FOUND, "Nobody"));
        resolveOrDefault("Nobody", DEFAULT_LANDLORD);
        assertNull(resolved.get());
        assertEquals(MessageKeys.PARTY_NOT_FOUND, onlyMessageSent());
    }

    @Test
    void noNameAndNoDefault_isRefused() {
        resolveOrDefault(null, null);
        assertNull(resolved.get());
        assertEquals(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, onlyMessageSent());
        verifyNoInteractions(resolver);
    }

    @Test
    void noName_usesTheResolvedDefault() {
        resolveOrDefault(null, DEFAULT_LANDLORD);
        assertEquals(DEFAULT_LANDLORD, resolved.get());
        verifyNoInteractions(resolver);
        verify(sender, never()).sendMessage(any(Component.class));
    }

    @Test
    void unresolvedDefaultTitleholder_isRefused() {
        DefaultParties defaults = new DefaultParties(GOV_SECURITY, DEFAULT_LANDLORD, null, true, null, List.of());
        messages.setMessage(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, "no default <role>");

        assertTrue(PartyArguments.refuseUnresolvedTitleholder(messages, sender, defaults));
        assertEquals("no default titleholder", onlyMessageSent());
    }

    @Test
    void absentDefaultTitleholder_isNotRefused() {
        DefaultParties defaults = new DefaultParties(GOV_SECURITY, DEFAULT_LANDLORD, null, false, null, List.of());

        assertFalse(PartyArguments.refuseUnresolvedTitleholder(messages, sender, defaults));
        verify(sender, never()).sendMessage(any(Component.class));
    }

    // --- Messages ---

    @Test
    void refusal_suppliesNameAndLowerCaseType() {
        messages.setMessage(MessageKeys.PARTY_TYPE_MISMATCH, "The account <name> is not a <type> account.");
        String text = plain(PartyArguments.refusal(messages, new PartyResolver.Resolution.Refused(
                MessageKeys.PARTY_TYPE_MISMATCH, "Acme", PartyType.BUSINESS, List.of())));
        assertEquals("The account Acme is not a business account.", text);
    }

    @Test
    void refusal_fillsTheChoices() {
        messages.setMessage(MessageKeys.PARTY_AMBIGUOUS_NAME, "<name>: <choices>");
        String text = plain(PartyArguments.refusal(messages, new PartyResolver.Resolution.Refused(
                MessageKeys.PARTY_AMBIGUOUS_NAME, "Acme", null, List.of("plr:Acme", "bus:Acme"))));
        assertEquals("Acme: plr:Acme, bus:Acme", text);
    }

    @Test
    void invalid_fillsTheTextAsNameAndPrefix() {
        messages.setMessage(MessageKeys.PARTY_UNKNOWN_PREFIX, "<type-prefix>: is not a type (<name>)");
        String text = plain(PartyArguments.invalid(messages,
                new PartyName.Parsed.Invalid(MessageKeys.PARTY_UNKNOWN_PREFIX, "x")));
        assertEquals("x: is not a type (x)", text);
    }

    // --- Suggestions ---

    @Test
    void accountSuggestions_areBareAndPrefixed() {
        UUID senderId = UUID.randomUUID();
        TreasuryApi treasury = mock(TreasuryApi.class);
        when(treasury.getAccountsByMember(senderId)).thenReturn(List.of(
                account(1, AccountType.GOVERNMENT, "Interior"),
                account(2, AccountType.BUSINESS, "Acme Inc."),
                account(3, AccountType.SYSTEM, " "),
                account(4, AccountType.PERSONAL, "Steve"),
                account(5, AccountType.GOVERNMENT, "Old").withArchived(true)));

        assertEquals(List.of("Interior", "gov:Interior", "\"Acme Inc.\"", "bus:\"Acme Inc.\"", "sys:#3"),
                PartyArguments.accountsOf(treasury, senderId).stream().map(Suggestion::suggestion).toList());
    }

    @Test
    void groupSuggestions_areBareAndPrefixed() {
        RealtyBackend backend = mock(RealtyBackend.class);
        when(backend.listGroupMappings()).thenReturn(List.of(
                new GroupMapping(Party.group("mayors", 1, AccountKind.GOVERNMENT), 0)));

        assertEquals(List.of("mayors", "grp:mayors"),
                PartyArguments.mappedGroups(backend).stream().map(Suggestion::suggestion).toList());
    }

    @Test
    void combined_dropsADuplicateName() {
        List<Suggestion> players = List.of(Suggestion.suggestion("Steve"));
        List<Suggestion> accounts = List.of(Suggestion.suggestion("Steve"), Suggestion.suggestion("gov:Steve"));

        assertEquals(List.of("Steve", "gov:Steve"),
                PartyArguments.combined(players, accounts).stream().map(Suggestion::suggestion).toList());
    }
}
