package io.github.md5sha256.realty.notify;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends a notice to the people behind a {@link Party}. A player is told directly; an account or a
 * group has to be expanded into its people, which does blocking I/O, so that happens on the database
 * executor. A failure to expand is logged and never thrown, so that a notice can never break the
 * action that caused it.
 */
public final class PartyNotices {

    private final RealtyEventDispatch events;
    private final PartyRecipients recipients;
    private final ExecutorState executorState;
    private final Logger logger;

    public PartyNotices(@NotNull RealtyEventDispatch events, @NotNull PartyRecipients recipients,
                        @NotNull ExecutorState executorState, @NotNull Logger logger) {
        this.events = events;
        this.recipients = recipients;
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
                    send(peopleOf(party, key), region, key, message));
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
            send(new ArrayList<>(people), region, key, message);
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
