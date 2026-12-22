package io.github.md5sha256.realty.command.util;

import com.google.common.util.concurrent.MoreExecutors;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyResolver.Resolution.Resolved;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.settings.DefaultParties;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

class PartyArgumentsTest {

    private static final Resolved GOV_SECURITY_FOUND = Resolved.account(42, AccountKind.GOVERNMENT);
    private static final Party GOV_SECURITY = GOV_SECURITY_FOUND.party();
    private static final Party DEFAULT_LANDLORD = Party.account(7, AccountKind.GOVERNMENT);

    /** Runs every task on the calling thread, so the tests see the result at once. */
    private static final ExecutorService DIRECT = MoreExecutors.newDirectExecutorService();
    private static final ExecutorState EXECUTORS = new ExecutorState(DIRECT, DIRECT, DIRECT);

    private final PartyResolver resolver = Mockito.mock(PartyResolver.class);
    private final CommandSender sender = Mockito.mock(CommandSender.class);
    // A key with no text renders as the key itself.
    private final MessageContainer messages = new MessageContainer();
    private final AtomicReference<Party> resolved = new AtomicReference<>();

    private String onlyMessageSent() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        Mockito.verify(sender).sendMessage(sent.capture());
        return PlainText.plain(sent.getValue());
    }

    private void resolveOrDefault(String typed, Party fallback) {
        PartyArguments.resolveOrDefault(resolver, EXECUTORS, messages, sender, "landlord", typed, fallback,
                resolved::set);
    }


    // --- resolveOrDefault and resolveThen ---

    @Test
    void aName_resolvesTheNamedParty() {
        Mockito.when(resolver.resolve(new PartyName.Typed(PartyType.GOVERNMENT, "GovSecurity"), PartyType.ALL, null))
                .thenReturn(GOV_SECURITY_FOUND);
        resolveOrDefault("gov:GovSecurity", DEFAULT_LANDLORD);
        Assertions.assertEquals(GOV_SECURITY, resolved.get());
        Mockito.verify(sender, Mockito.never()).sendMessage(ArgumentMatchers.any(Component.class));
    }

    @Test
    void aQuotedName_resolvesTheWholeName() {
        Mockito.when(resolver.resolve(new PartyName.Bare("Acme Inc."), PartyType.ALL, null))
                .thenReturn(GOV_SECURITY_FOUND);
        resolveOrDefault("\"Acme Inc.\"", DEFAULT_LANDLORD);
        Assertions.assertEquals(GOV_SECURITY, resolved.get());
    }

    @Test
    void anInvalidName_isRefusedBeforeAnyLookup() {
        resolveOrDefault("x:foo", DEFAULT_LANDLORD);
        Assertions.assertNull(resolved.get());
        Assertions.assertEquals(MessageKeys.PARTY_UNKNOWN_PREFIX, onlyMessageSent());
        Mockito.verifyNoInteractions(resolver);
    }

    @Test
    void resolveThen_passesTheAcceptedTypes() {
        Mockito.when(resolver.resolve(new PartyName.Bare("Interior"), PartyType.ACCOUNTS, null))
                .thenReturn(GOV_SECURITY_FOUND);
        PartyArguments.resolveThen(resolver, EXECUTORS, messages, sender, "Interior", PartyType.ACCOUNTS,
                resolved::set);
        Assertions.assertEquals(GOV_SECURITY, resolved.get());
    }

    /** The list command's next step reads the database, so the main thread would only delay it. */
    @Test
    void resolveNamedThen_staysOffTheMainThread() {
        Mockito.when(resolver.resolve(new PartyName.Bare("Interior"), PartyType.ALL, null))
                .thenReturn(GOV_SECURITY_FOUND);
        ExecutorState noMainThread = new ExecutorState(task -> Assertions.fail("ran on the main thread"), DIRECT, DIRECT);
        AtomicReference<Resolved> found = new AtomicReference<>();
        PartyArguments.resolveNamedThen(resolver, noMainThread, messages, sender, "Interior", PartyType.ALL, found::set);
        Assertions.assertEquals(GOV_SECURITY_FOUND, found.get());
    }

    /** An account's name can come from Treasury, which is a database read. */
    @Test
    void resolveDisplayedThen_readsTheNameBeforeTheMainThread() {
        Mockito.when(resolver.resolve(new PartyName.Bare("Interior"), PartyType.ALL, null))
                .thenReturn(GOV_SECURITY_FOUND);
        PartyNames names = Mockito.mock(PartyNames.class);
        Mockito.when(names.display(GOV_SECURITY)).thenReturn("Interior (gov)");
        List<Runnable> mainThread = new ArrayList<>();
        AtomicReference<String> shown = new AtomicReference<>();
        PartyArguments.resolveDisplayedThen(resolver, names, new ExecutorState(mainThread::add, DIRECT, DIRECT),
                messages, sender, "Interior", PartyType.ALL, (party, name) -> {
                    resolved.set(party);
                    shown.set(name);
                });
        Mockito.verify(names).display(GOV_SECURITY);
        Assertions.assertNull(resolved.get());

        mainThread.forEach(Runnable::run);
        Assertions.assertEquals(GOV_SECURITY, resolved.get());
        Assertions.assertEquals("Interior (gov)", shown.get());
    }

    @Test
    void aRefusal_isSentToTheSender() {
        Mockito.when(resolver.resolve(new PartyName.Bare("Nobody"), PartyType.ALL, null))
                .thenReturn(new PartyRefusal(MessageKeys.PARTY_NOT_FOUND, "Nobody"));
        resolveOrDefault("Nobody", DEFAULT_LANDLORD);
        Assertions.assertNull(resolved.get());
        Assertions.assertEquals(MessageKeys.PARTY_NOT_FOUND, onlyMessageSent());
    }

    @Test
    void noNameAndNoDefault_isRefused() {
        resolveOrDefault(null, null);
        Assertions.assertNull(resolved.get());
        Assertions.assertEquals(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, onlyMessageSent());
        Mockito.verifyNoInteractions(resolver);
    }

    @Test
    void noName_usesTheResolvedDefault() {
        resolveOrDefault(null, DEFAULT_LANDLORD);
        Assertions.assertEquals(DEFAULT_LANDLORD, resolved.get());
        Mockito.verifyNoInteractions(resolver);
        Mockito.verify(sender, Mockito.never()).sendMessage(ArgumentMatchers.any(Component.class));
    }

    @Test
    void unresolvedDefaultTitleholder_isRefused() {
        DefaultParties defaults = new DefaultParties(GOV_SECURITY, DEFAULT_LANDLORD, null, true, null, List.of(), List.of());
        messages.setMessage(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, "no default <role>");

        Assertions.assertTrue(PartyArguments.refuseUnresolvedTitleholder(messages, sender, defaults));
        Assertions.assertEquals("no default titleholder", onlyMessageSent());
    }

    @Test
    void absentDefaultTitleholder_isNotRefused() {
        DefaultParties defaults = new DefaultParties(GOV_SECURITY, DEFAULT_LANDLORD, null, false, null, List.of(), List.of());

        Assertions.assertFalse(PartyArguments.refuseUnresolvedTitleholder(messages, sender, defaults));
        Mockito.verify(sender, Mockito.never()).sendMessage(ArgumentMatchers.any(Component.class));
    }

    // --- Messages ---

    @Test
    void refusal_fillsTheNameAndTheRefusalsPlaceholders() {
        messages.setMessage(MessageKeys.PARTY_AMBIGUOUS_NAME, "<name>: <choices>");
        String text = PlainText.plain(PartyArguments.message(messages, new PartyRefusal(
                MessageKeys.PARTY_AMBIGUOUS_NAME, "Acme", Map.of(PartyPlaceholders.CHOICES, "plr:Acme, bus:Acme"))));
        Assertions.assertEquals("Acme: plr:Acme, bus:Acme", text);
    }

    @Test
    void invalid_fillsTheTextAsName() {
        messages.setMessage(MessageKeys.PARTY_UNKNOWN_PREFIX, "<name>: is not a type");
        String text = PlainText.plain(PartyArguments.message(messages,
                new PartyRefusal(MessageKeys.PARTY_UNKNOWN_PREFIX, "x")));
        Assertions.assertEquals("x: is not a type", text);
    }
}
