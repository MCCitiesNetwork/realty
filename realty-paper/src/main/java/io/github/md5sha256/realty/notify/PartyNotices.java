package io.github.md5sha256.realty.notify;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends a notice to the people behind a {@link Party}. A player is told directly; an account or a
 * group has to be expanded into its people, which does blocking I/O, so that happens on the database
 * executor. A failure to expand is logged and never thrown, so that a notice can never break the
 * action that caused it.
 *
 * <p>Someone may act for several accounts and groups, so a notice to a party that is not a player
 * ends with that party's name.</p>
 */
public final class PartyNotices {

    private final RealtyEventDispatch events;
    private final PartyRecipients recipients;
    private final PartyNames names;
    private final MessageContainer messages;
    private final ExecutorState executorState;
    private final Logger logger;

    public PartyNotices(@NotNull RealtyEventDispatch events, @NotNull PartyRecipients recipients,
                        @NotNull PartyNames names, @NotNull MessageContainer messages,
                        @NotNull ExecutorState executorState, @NotNull Logger logger) {
        this.events = events;
        this.recipients = recipients;
        this.names = names;
        this.messages = messages;
        this.executorState = executorState;
        this.logger = logger;
    }

    /** Tells the people who act for {@code party}, if it names anyone. */
    public void toParty(@Nullable Party party, @Nullable WorldGuardRegion region, @NotNull String key,
                        @NotNull Component message) {
        switch (party) {
            case null -> {
            }
            case Party.Personal personal -> send(List.of(personal.playerUuid()), region, key, message);
            case Party.Account _, Party.Group _ -> this.executorState.dbExec().execute(() ->
                    send(peopleOf(party, key), region, key, addressed(party, message)));
        }
    }

    /**
     * As {@link #toParty(Party, WorldGuardRegion, String, Component)}, for a message that names
     * {@code named}. An account's name may have to be read from Treasury, so that too happens on the
     * database executor.
     */
    public void toParty(@Nullable Party party, @Nullable WorldGuardRegion region, @NotNull String key,
                        @NotNull Party named, @NotNull Function<String, Component> message) {
        if (named instanceof Party.Account) {
            this.executorState.dbExec().execute(() -> toParty(party, region, key, message.apply(nameOf(named))));
        } else {
            toParty(party, region, key, message.apply(this.names.display(named)));
        }
    }

    /**
     * Tells each buyer, bidder or offerer: the people who act for the party, and the player who
     * placed the bid or offer for it, who may have left it since. Nobody is told twice.
     */
    public void toPlaced(@NotNull List<RealtyBackend.Placed> placed, @Nullable WorldGuardRegion region,
                         @NotNull String key, @NotNull Component message) {
        if (placed.stream().allMatch(each -> each.party() instanceof Party.Personal)) {
            tellEach(placed, region, key, message);
        } else {
            this.executorState.dbExec().execute(() -> tellEach(placed, region, key, message));
        }
    }

    private void tellEach(@NotNull List<RealtyBackend.Placed> placed, @Nullable WorldGuardRegion region,
                          @NotNull String key, @NotNull Component message) {
        Set<UUID> told = new HashSet<>();
        for (RealtyBackend.Placed each : placed) {
            Set<UUID> people = new LinkedHashSet<>();
            people.add(each.placedBy());
            people.addAll(peopleOf(each.party(), key));
            people.removeIf(person -> !told.add(person));
            if (!people.isEmpty()) {
                send(new ArrayList<>(people), region, key, addressed(each.party(), message));
            }
        }
    }

    /** The message, ending with the party it is for unless that is a player. */
    private @NotNull Component addressed(@NotNull Party party, @NotNull Component message) {
        return party instanceof Party.Personal ? message : this.messages.messageFor(MessageKeys.PARTY_NOTICE,
                Placeholder.component("notice", message), Placeholder.unparsed("party", nameOf(party)));
    }

    /** The party's name, or its account's id when Treasury cannot be asked: a notice is sent either way. */
    private @NotNull String nameOf(@NotNull Party party) {
        try {
            return this.names.display(party);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not read the name of " + party, ex);
            return party instanceof Party.Account account ? "#" + account.accountId() : party.toString();
        }
    }

    private @NotNull List<UUID> peopleOf(@NotNull Party party, @NotNull String key) {
        try {
            return this.recipients.expand(party);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not notify " + party + " about " + key, ex);
            return List.of();
        }
    }

    private void send(@NotNull List<UUID> people, @Nullable WorldGuardRegion region, @NotNull String key,
                      @NotNull Component message) {
        if (!people.isEmpty()) {
            this.events.fireSync(new RealtyNotificationEvent(people, key, message, region));
        }
    }
}
