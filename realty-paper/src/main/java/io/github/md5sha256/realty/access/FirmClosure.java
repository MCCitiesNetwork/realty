package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionRef;
import io.github.md5sha256.realty.api.RealtyBackend.Succession;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Passes a closed firm's plots to its proprietor. Business pays a disbanded firm's balance to the
 * proprietor and archives its account, which can then be paid nothing, so the land follows the money.
 * Business announces no closure, so each run looks at every business account Realty uses.
 */
public final class FirmClosure {

    private record Closed(@NotNull Party.Account account, @NotNull Party.Personal proprietor) {
    }

    private final RealtyBackend backend;
    private final TreasuryApi treasury;
    private final FirmStaff staff;
    private final BiFunction<UUID, String, @Nullable WorldGuardRegion> worldGuard;
    private final RegionQueue queue;
    private final BiFunction<String, UUID, CompletableFuture<Void>> redraw;
    private final IntFunction<String> accountNames;
    private final MessageContainer messages;
    private final Consumer<RealtyNotificationEvent> notices;
    private final Executor dbExecutor;
    private final Executor mainThreadExecutor;
    private final Logger logger;

    /**
     * What was last warned of about each archived account, so that it is logged once. Only a run uses it,
     * and runs never overlap.
     */
    private final Map<Integer, String> warned = new HashMap<>();
    /** The run in progress. Guarded by {@code this}. */
    private @Nullable CompletableFuture<Void> running;

    /**
     * @param worldGuard   finds a region by world and id on the main thread, or gives {@code null}
     * @param redraw       redraws a region's flags and signs, in a turn of its own in the region's queue
     * @param accountNames an account's name in Treasury, asked on the database executor
     * @param notices      delivers a notice, from any thread
     */
    public FirmClosure(@NotNull RealtyBackend backend, @NotNull TreasuryApi treasury, @NotNull FirmStaff staff,
                       @NotNull BiFunction<UUID, String, @Nullable WorldGuardRegion> worldGuard,
                       @NotNull RegionQueue queue,
                       @NotNull BiFunction<String, UUID, CompletableFuture<Void>> redraw,
                       @NotNull IntFunction<String> accountNames, @NotNull MessageContainer messages,
                       @NotNull Consumer<RealtyNotificationEvent> notices, @NotNull Executor dbExecutor,
                       @NotNull Executor mainThreadExecutor, @NotNull Logger logger) {
        this.backend = backend;
        this.treasury = treasury;
        this.staff = staff;
        this.worldGuard = worldGuard;
        this.queue = queue;
        this.redraw = redraw;
        this.accountNames = accountNames;
        this.messages = messages;
        this.notices = notices;
        this.dbExecutor = dbExecutor;
        this.mainThreadExecutor = mainThreadExecutor;
        this.logger = logger;
    }

    /**
     * The proprietor to pass an account's plots to, or empty when its firm has not closed: that takes an
     * archived account that Business links to no firm. Asks Treasury and Business, so call it on the
     * database executor.
     */
    @NotNull Optional<UUID> successor(int accountId) {
        Account account = this.treasury.getAccountById(accountId);
        if (account == null || !account.isArchived()) {
            this.warned.remove(accountId);
            return Optional.empty();
        }
        return switch (this.staff.forAccount(accountId)) {
            case FirmStaff.Result.NoFirm _ when account.getOwnerUuid() != null -> Optional.of(account.getOwnerUuid());
            case FirmStaff.Result.NoFirm _ -> stays(accountId, "its firm has closed, but Treasury names no owner");
            case FirmStaff.Result.Staff firm when firm.disbanded() -> stays(accountId, "firm #" + firm.firmId()
                    + " was disbanded, but the account is still linked to it; run the disband again");
            case FirmStaff.Result.Staff firm -> stays(accountId, "account #" + accountId + " is archived, but firm #"
                    + firm.firmId() + " is open");
            // Asked again on the next run. The sync reports it where it matters.
            case FirmStaff.Result.Unavailable _ -> Optional.empty();
        };
    }

    private @NotNull Optional<UUID> stays(int accountId, @NotNull String why) {
        if (!why.equals(this.warned.put(accountId, why))) {
            this.logger.warning("The plots of account #" + accountId + " stay with it: " + why + ".");
        }
        return Optional.empty();
    }

    /**
     * Finds the closed firms and passes on their plots. A request made during a run shares it. Repeating
     * it changes nothing, so a run cut short is finished by the next. Call it on any thread.
     */
    public @NotNull CompletableFuture<Void> passOn() {
        CompletableFuture<Void> started;
        synchronized (this) {
            if (this.running != null) {
                return this.running;
            }
            started = new CompletableFuture<>();
            this.running = started;
        }
        CompletableFuture<Void> work = CompletableFuture.supplyAsync(this::closedFirms, this.dbExecutor)
                .thenCompose(closed -> each(closed, this::passOn));
        work.whenComplete((ignored, ex) -> {
            synchronized (this) {
                this.running = null;
            }
            if (ex != null) {
                started.completeExceptionally(ex);
            } else {
                started.complete(null);
            }
        });
        return started;
    }

    private @NotNull List<Closed> closedFirms() {
        List<Closed> closed = new ArrayList<>();
        for (Party.Account account : this.backend.listBusinessAccountsInUse()) {
            try {
                successor(account.accountId())
                        .ifPresent(owner -> closed.add(new Closed(account, new Party.Personal(owner))));
            } catch (RuntimeException ex) {
                this.logger.log(Level.WARNING, "Could not tell whether the firm of account #" + account.accountId()
                        + " has closed; it will be tried again", ex);
            }
        }
        return closed;
    }

    private @NotNull CompletableFuture<Void> passOn(@NotNull Closed firm) {
        Set<String> received = new HashSet<>();
        return CompletableFuture.supplyAsync(() -> this.backend.regionsNaming(firm.account()), this.dbExecutor)
                .thenCompose(regions -> each(regions, region -> passOn(firm, region, received)))
                .thenRunAsync(() -> {
                    this.backend.succeedPartyElsewhere(firm.account(), firm.proprietor());
                    if (!received.isEmpty()) {
                        tell(firm, received);
                    }
                }, this.dbExecutor)
                .exceptionally(ex -> {
                    this.logger.log(Level.WARNING, "Could not pass on everything of the closed account #"
                            + firm.account().accountId() + "; it will be tried again", ex);
                    return null;
                });
    }

    private @NotNull CompletableFuture<Void> passOn(@NotNull Closed firm, @NotNull RegionRef named,
                                                    @NotNull Set<String> received) {
        return CompletableFuture.supplyAsync(
                        () -> Optional.ofNullable(this.worldGuard.apply(named.worldId(), named.regionId())),
                        this.mainThreadExecutor)
                // A region WorldGuard cannot show now waits: its owners could not be changed with its title.
                .thenCompose(region -> region.isEmpty() ? CompletableFuture.completedFuture(Succession.NOTHING)
                        : this.queue.inTurn(region.get(), () -> Succession.NOTHING, current -> inTurn(firm, current)))
                .thenCompose(passed -> {
                    if (passed.title() || passed.landlord()) {
                        received.add(named.regionId());
                    }
                    return passed.title() || passed.landlord() || passed.authority()
                            ? this.redraw.apply(named.regionId(), named.worldId())
                            : CompletableFuture.completedFuture(null);
                })
                .exceptionally(ex -> {
                    this.logger.log(Level.WARNING, "Could not pass on region " + named.regionId()
                            + " of the closed account #" + firm.account().accountId() + "; it will be tried again", ex);
                    return null;
                });
    }

    private @NotNull CompletableFuture<Succession> inTurn(@NotNull Closed firm, @NotNull WorldGuardRegion region) {
        return CompletableFuture.supplyAsync(() -> this.backend.succeedParty(region.region().getId(),
                        region.world().getUID(), firm.account(), firm.proprietor()), this.dbExecutor)
                .thenApplyAsync(passed -> {
                    if (passed.title()) {
                        TitleOwners.apply(region.region(),
                                new TitleOwners.Owners.Known(Set.of(firm.proprietor().playerUuid()), Set.of()));
                    }
                    return passed;
                }, this.mainThreadExecutor);
    }

    private void tell(@NotNull Closed firm, @NotNull Set<String> received) {
        String name = this.accountNames.apply(firm.account().accountId());
        UUID proprietor = firm.proprietor().playerUuid();
        this.logger.info(name + " (account #" + firm.account().accountId() + ") has closed. Passed to its proprietor "
                + proprietor + ": " + String.join(", ", received.stream().sorted().toList()));
        this.notices.accept(new RealtyNotificationEvent(List.of(proprietor), MessageKeys.NOTIFICATION_FIRM_CLOSED,
                this.messages.messageFor(MessageKeys.NOTIFICATION_FIRM_CLOSED, Placeholder.unparsed("firm", name),
                        Placeholder.unparsed("count", String.valueOf(received.size()))), null));
    }

    /**
     * Runs {@code work} on the items one after another. Not at once: two successions could each write a row
     * the other had read, and the database refuses the second.
     */
    private static <T> @NotNull CompletableFuture<Void> each(@NotNull List<T> items,
                                                             @NotNull Function<T, CompletableFuture<Void>> work) {
        CompletableFuture<Void> done = CompletableFuture.completedFuture(null);
        for (T item : items) {
            done = done.thenCompose(ignored -> work.apply(item));
        }
        return done;
    }
}
