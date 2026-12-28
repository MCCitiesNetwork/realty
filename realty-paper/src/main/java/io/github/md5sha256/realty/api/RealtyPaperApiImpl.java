package io.github.md5sha256.realty.api;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.access.RegionQueue;
import io.github.md5sha256.realty.access.TitleOwners;
import io.github.md5sha256.realty.api.event.AuctionBidEvent;
import io.github.md5sha256.realty.api.event.AuctionBidPlacedEvent;
import io.github.md5sha256.realty.api.event.AuctionCancelledEvent;
import io.github.md5sha256.realty.api.event.AuctionCreateEvent;
import io.github.md5sha256.realty.api.event.AuctionCreatedEvent;
import io.github.md5sha256.realty.api.event.AuctionWonPurchaseEvent;
import io.github.md5sha256.realty.api.event.FeeApprovedEvent;
import io.github.md5sha256.realty.api.event.FeeChangeEvent;
import io.github.md5sha256.realty.api.event.FeeChangedEvent;
import io.github.md5sha256.realty.api.event.FeeRejectedEvent;
import io.github.md5sha256.realty.api.event.FeeRemovedEvent;
import io.github.md5sha256.realty.api.event.LeaseExpiredEvent;
import io.github.md5sha256.realty.api.event.LeaseTerminatedEvent;
import io.github.md5sha256.realty.api.event.LevyChangeEvent;
import io.github.md5sha256.realty.api.event.LevyChangedEvent;
import io.github.md5sha256.realty.api.event.OfferAcceptEvent;
import io.github.md5sha256.realty.api.event.OfferAcceptedEvent;
import io.github.md5sha256.realty.api.event.OfferPlaceEvent;
import io.github.md5sha256.realty.api.event.OfferPlacedEvent;
import io.github.md5sha256.realty.api.event.OfferPurchaseCompletedEvent;
import io.github.md5sha256.realty.api.event.OfferRejectedEvent;
import io.github.md5sha256.realty.api.event.OfferWithdrawnEvent;
import io.github.md5sha256.realty.api.event.OffersToggledEvent;
import io.github.md5sha256.realty.api.event.RealtyRegionEvent;
import io.github.md5sha256.realty.api.event.RegionRedefineEvent;
import io.github.md5sha256.realty.api.event.RegionRedefinedEvent;
import io.github.md5sha256.realty.api.event.RegionRenameEvent;
import io.github.md5sha256.realty.api.event.RegionRenamedEvent;
import io.github.md5sha256.realty.api.event.ScheduledSubregionDeletedEvent;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.command.util.SafeLocationFinder;
import io.github.md5sha256.realty.command.util.SubregionSelectionValidator;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdModificationView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.RealtySignEntity;
import io.github.md5sha256.realty.economy.EconomyProvider;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.economy.PaymentResult;
import io.github.md5sha256.realty.economy.SaleSettlement;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.schematic.CaptureCooldown;
import io.github.md5sha256.realty.schematic.CaptureRegistry;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public class RealtyPaperApiImpl implements RealtyPaperApi, RegionQueue {

    private final Server server;
    private final RealtyBackend realtyApi;
    private final EconomyProvider economyProvider;
    private final ExecutorState executorState;
    private final Database database;
    private final RegionProfileService regionProfileService;
    private final SignTextApplicator signTextApplicator;
    private final SignCache signCache;
    private final LongSupplier terminationNoticeSeconds;
    private final IntSupplier subregionMinVolume;
    private final WorldGuardRegionRemoval worldGuardRegionRemoval;
    private final RegionContainer regionContainer;
    private final WorldGuardRegionRename worldGuardRegionRename;
    private final WorldGuardRegionRedefine worldGuardRegionRedefine;
    private final CaptureRegistry captureRegistry;
    private final CaptureCooldown captureCooldown;
    private final SafeLocationFinder safeLocationFinder;
    private final PlayerNameService playerNameService;
    private final AccountNameService accountNameService;
    private final ActorContexts actorContexts;
    private final TitleOwners titleOwners;
    private final RealtyEventDispatch events;
    private final HoldingAccount holding;
    private final SaleSettlement settlement;
    /** The database executor, for what follows a payment and must run even when the server stops. */
    private final Executor afterPaymentExec;
    private final UnpaidReservations unpaidReservations;
    private final Logger logger;

    /**
     * Per-region serialisation chains. Each entry is the tail of a queue of
     * pending operations for one region; a new operation chains onto the tail
     * so it begins only after the previous operation on that region has fully
     * settled. See {@link #serializeByRegion}.
     */
    private final ConcurrentMap<String, CompletableFuture<?>> regionLocks = new ConcurrentHashMap<>();

    public RealtyPaperApiImpl(@NotNull Server server,
                              @NotNull RealtyBackend realtyApi,
                              @NotNull EconomyProvider economyProvider,
                              @NotNull ExecutorState executorState,
                              @NotNull Database database,
                              @NotNull RegionProfileService regionProfileService,
                              @NotNull SignTextApplicator signTextApplicator,
                              @NotNull SignCache signCache,
                              @NotNull LongSupplier terminationNoticeSeconds,
                              @NotNull IntSupplier subregionMinVolume,
                              @NotNull SafeLocationFinder safeLocationFinder,
                              @NotNull PlayerNameService playerNameService,
                              @NotNull AccountNameService accountNameService,
                              @NotNull ActorContexts actorContexts,
                              @NotNull TitleOwners titleOwners,
                              @NotNull RealtyEventDispatch events,
                              @NotNull HoldingAccount holding,
                              @NotNull SaleSettlement settlement,
                              @NotNull WorldGuardRegionRemoval worldGuardRegionRemoval,
                              @NotNull RegionContainer regionContainer,
                              @NotNull WorldGuardRegionRename worldGuardRegionRename,
                              @NotNull WorldGuardRegionRedefine worldGuardRegionRedefine,
                              @NotNull CaptureRegistry captureRegistry,
                              @NotNull CaptureCooldown captureCooldown,
                              @NotNull Logger logger) {
        this.worldGuardRegionRemoval = worldGuardRegionRemoval;
        this.regionContainer = regionContainer;
        this.worldGuardRegionRename = worldGuardRegionRename;
        this.worldGuardRegionRedefine = worldGuardRegionRedefine;
        this.captureRegistry = captureRegistry;
        this.captureCooldown = captureCooldown;
        this.server = server;
        this.realtyApi = realtyApi;
        this.economyProvider = economyProvider;
        this.executorState = executorState;
        this.afterPaymentExec = DatabaseExecutor.mustFinish(executorState.dbExec());
        this.unpaidReservations = new UnpaidReservations(logger);
        this.database = database;
        this.regionProfileService = regionProfileService;
        this.signTextApplicator = signTextApplicator;
        this.signCache = signCache;
        this.terminationNoticeSeconds = terminationNoticeSeconds;
        this.subregionMinVolume = subregionMinVolume;
        this.safeLocationFinder = safeLocationFinder;
        this.playerNameService = playerNameService;
        this.accountNameService = accountNameService;
        this.actorContexts = actorContexts;
        this.titleOwners = titleOwners;
        this.events = events;
        this.holding = holding;
        this.settlement = settlement;
        this.logger = logger;
    }

    private static final String PAYMENT_IN_PROGRESS = "an earlier payment is still being processed";


    /** In this version a tenant is always a player. */
    private static final String ONLY_PLAYERS = "only a player can be tenant in this version";

    private static boolean isPlayerOrNobody(@Nullable Party party) {
        return party == null || party instanceof Party.Personal;
    }

    private static <T> @NotNull CompletableFuture<T> refuseHoldingAccount() {
        return CompletableFuture.failedFuture(new IllegalArgumentException(
                "the account Realty holds instalments in cannot hold a role"));
    }

    private static @Nullable Party playerParty(@Nullable UUID playerId) {
        return playerId == null ? null : Party.personal(playerId);
    }

    @Override
    public void setSafeBlockPredicate(@NotNull Predicate<Block> predicate) {
        this.safeLocationFinder.setSafetyPredicate(predicate);
    }

    @Override
    public @NotNull PlayerNameService playerNameService() {
        return this.playerNameService;
    }

    @Override
    public @NotNull AccountNameService accountNameService() {
        return this.accountNameService;
    }

    @Override
    public @NotNull CompletableFuture<ActorContext> actorContext(@NotNull OfflinePlayer player,
                                                                 boolean bypass,
                                                                 @NotNull WorldGuardRegion region,
                                                                 @NotNull Party... extra) {
        return CompletableFuture.supplyAsync(() -> this.actorContexts.forRegion(player, bypass, region, extra),
                this.executorState.dbExec());
    }

    /**
     * Serialises an economy-affecting operation against all other operations on
     * the same region, so their DB and economy phases can never interleave.
     *
     * <p>Each region maintains a chain of pending operations. The supplied
     * {@code operation} is not started until every previously queued operation
     * on the same region has fully settled (DB mutation <em>and</em> economy
     * transfer complete). Operations on different regions remain fully
     * concurrent. This closes the time-of-check/time-of-use window where, for
     * example, {@code unrent} could compute a refund from an {@code endDate}
     * that a concurrent, not-yet-paid {@code extend} had committed.</p>
     *
     * <p>A write of a region's terms or parties moves no money but goes through
     * here too. A purchase or a tenancy is stored before it is paid for, so until
     * the payment settles the database names a holder who may yet be rolled
     * back, and a write started then would be authorised by that holder.</p>
     *
     * @param regionId  the WorldGuard region id
     * @param worldId   the world the region belongs to
     * @param operation factory that builds the operation's future; invoked only
     *                  once it is this operation's turn on the region
     * @param <T>       the operation result type
     * @return a future completing with the operation's result
     */
    <T> @NotNull CompletableFuture<T> serializeByRegion(@NotNull String regionId,
                                                        @NotNull UUID worldId,
                                                        @NotNull Supplier<CompletableFuture<T>> operation) {
        String key = worldId + ":" + regionId;
        CompletableFuture<T> result = new CompletableFuture<>();
        // The tail never completes exceptionally, so the chain always keeps flowing.
        CompletableFuture<?> newTail = result.handle((value, ex) -> null);
        CompletableFuture<?> previousTail = regionLocks.put(key, newTail);
        CompletableFuture<?> predecessor =
                previousTail == null ? CompletableFuture.completedFuture(null) : previousTail;
        predecessor.whenComplete((ignoredValue, ignoredEx) -> {
            CompletableFuture<T> op;
            try {
                op = operation.get();
            } catch (Throwable t) {
                result.completeExceptionally(t);
                return;
            }
            op.whenComplete((value, ex) -> {
                if (ex != null) {
                    result.completeExceptionally(ex);
                } else {
                    result.complete(value);
                }
            });
        });
        // Drop the entry once this operation finishes, but only if nothing newer
        // has since been queued behind it (conditional remove is atomic).
        result.whenComplete((value, ex) -> regionLocks.remove(key, newTail));
        return result;
    }

    /**
     * Runs {@code operation} in the region's queue with the region as WorldGuard has it when the
     * operation's turn comes: an operation queued behind a redefine would otherwise act on the
     * region object the redefine replaced, which WorldGuard no longer has. When WorldGuard no
     * longer has the region, {@code gone} is the result and the operation does not run.
     */
    <T> @NotNull CompletableFuture<T> serializeRegion(@NotNull WorldGuardRegion region,
                                                      @NotNull Supplier<T> gone,
                                                      @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
        return serializeByRegion(region.region().getId(), region.world().getUID(),
                () -> reread(region, gone, operation));
    }

    @Override
    public <T> @NotNull CompletableFuture<T> inTurn(@NotNull WorldGuardRegion region, @NotNull Supplier<T> gone,
            @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
        return serializeRegion(region, gone, operation);
    }

    /**
     * Runs {@code operation} with the region as WorldGuard has it now, or gives {@code gone} when
     * WorldGuard no longer has it. For an operation that already holds the region's queue.
     */
    private <T> @NotNull CompletableFuture<T> reread(@NotNull WorldGuardRegion region,
                                                     @NotNull Supplier<T> gone,
                                                     @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
        return onMainThread(() -> inWorldGuard(region)).thenCompose(now -> now.map(operation)
                .orElseGet(() -> CompletableFuture.completedFuture(gone.get())));
    }

    /**
     * The region as WorldGuard has it now; empty when it is gone. A world without a region manager
     * has nothing to re-read, so the region is given back as it is. Main thread.
     */
    private @NotNull Optional<WorldGuardRegion> inWorldGuard(@NotNull WorldGuardRegion region) {
        RegionManager regionManager = regionManager(region.world());
        if (regionManager == null) {
            return Optional.of(region);
        }
        return Optional.ofNullable(regionManager.getRegion(region.region().getId()))
                .map(now -> new WorldGuardRegion(now, region.world()));
    }

    /**
     * Runs {@code supplier} on the main thread: at once when already there, else on the next tick.
     * Not always the next tick, which would delay every call that did not have to wait.
     */
    private <U> @NotNull CompletableFuture<U> onMainThread(@NotNull Supplier<U> supplier) {
        if (server.isPrimaryThread()) {
            return CompletableFuture.completedFuture(supplier.get());
        }
        return CompletableFuture.supplyAsync(supplier, executorState.mainThreadExec());
    }

    /**
     * Stores something in the database on its thread, then moves the money for it on the main thread.
     * Between the two it is an unpaid reservation. When the payment cannot start, because the server
     * is stopping, it is undone on the thread that finds out, before the region's next operation runs:
     * the database executor may take no more work by then. A payment that has started rolls back its
     * own failures.
     *
     * @param what    names the reservation in the log
     * @param reserve stores the reservation
     * @param undo    how to undo what {@code reserve} stored, or null when it stored nothing
     * @param pay     moves the money
     * @param error   the result for a failure, from its message
     */
    private <S, T> @NotNull CompletableFuture<T> reserveThenPay(@NotNull String what,
                                                                @NotNull Supplier<S> reserve,
                                                                @NotNull Function<S, @Nullable Runnable> undo,
                                                                @NotNull Function<S, CompletableFuture<T>> pay,
                                                                @NotNull Function<String, T> error) {
        AtomicReference<UnpaidReservations.Reservation> unpaid = new AtomicReference<>();
        return CompletableFuture.supplyAsync(() -> {
            S stored = reserve.get();
            Runnable undoStored = undo.apply(stored);
            if (undoStored != null) {
                unpaid.set(unpaidReservations.hold(what, undoStored));
            }
            return stored;
        }, executorState.dbExec()).thenComposeAsync(stored -> {
            UnpaidReservations.Reservation reservation = unpaid.get();
            if (reservation != null && !reservation.startPayment()) {
                throw new IllegalStateException("Realty is stopping");
            }
            return pay.apply(stored);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            UnpaidReservations.Reservation reservation = unpaid.get();
            if (reservation != null) {
                reservation.undo();
            }
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return error.apply(String.valueOf(cause.getMessage()));
        });
    }

    /**
     * Undoes what is stored but was not paid for. Called when the server stops, once the database
     * executor has finished and while the database is still open: a payment still waiting for the
     * main thread will never run.
     */
    public void undoUnpaidReservations() {
        unpaidReservations.undoAll();
    }

    /** Why a create refuses a region WorldGuard no longer has by the time its turn comes. */
    private static @NotNull String goneFromWorldGuard(@NotNull String regionId) {
        return "WorldGuard no longer has region " + regionId;
    }

    /** The world's WorldGuard region manager; {@code null} when WorldGuard is off in that world. */
    private @Nullable RegionManager regionManager(@NotNull World world) {
        return regionContainer.get(BukkitAdapter.adapt(world));
    }

    // ═══════════════════════════════════════════════════
    // COMPLEX OPERATIONS
    // ═══════════════════════════════════════════════════

    /** A title written, what the region's flags and signs then show, and who owns it in WorldGuard. */
    private record TitleWritten<T>(@NotNull T result, @NotNull Map<String, String> placeholders,
                                   @NotNull TitleOwners.Owners owners) {}

    /**
     * For a title that has moved for good: ends the last holder's plot access and reads what the world
     * must show. Runs on the database executor.
     */
    private <T> @NotNull TitleWritten<T> titleWritten(@NotNull T result, @NotNull String regionId,
                                                      @NotNull UUID worldId, @Nullable Party holder) {
        clearAccess(regionId, worldId);
        return titleRead(result, regionId, worldId, holder);
    }

    /**
     * Deletes the region's access entries, so that the next sync does not let the last holder's people
     * back in. Every path that clears a region's members calls this too, once what it does can no longer
     * be rolled back. Runs on the database executor.
     */
    private void clearAccess(@NotNull String regionId, @NotNull UUID worldId) {
        try {
            realtyApi.clearPlotAccess(regionId, worldId);
        } catch (RuntimeException ex) {
            // What the caller did has been stored, so it must still be shown in the world.
            logger.log(Level.SEVERE, "The members of " + regionId + " were cleared, but its access entries could"
                    + " not be deleted. Remove them with /realty remove, or the next sync lets those people in.", ex);
        }
    }

    /** {@link #titleWritten} for a title that may still be taken back, so nobody's access ends yet. */
    private <T> @NotNull TitleWritten<T> titleRead(@NotNull T result, @NotNull String regionId,
                                                   @NotNull UUID worldId, @Nullable Party holder) {
        return new TitleWritten<>(result, realtyApi.getRegionPlaceholders(regionId, worldId),
                titleOwners.of(holder));
    }

    private static <T> @NotNull TitleWritten<T> nothingWritten(@NotNull T result) {
        return new TitleWritten<>(result, Map.of(), new TitleOwners.Owners.Known(Set.of(), Set.of()));
    }

    /**
     * Gives the region the owners its new titleholder brings. When they could not be read the region
     * is left without any, rather than with the last holder's: the access sync fills them in.
     */
    private void giveOwners(@NotNull ProtectedRegion region, @Nullable Party holder,
                            @NotNull TitleOwners.Owners owners) {
        switch (owners) {
            case TitleOwners.Owners.Known known -> TitleOwners.apply(region, known);
            case TitleOwners.Owners.Unknown(String reason) -> leaveWithoutOwners(region, holder, reason);
            case TitleOwners.Owners.Archived(String reason) -> leaveWithoutOwners(region, holder, reason);
        }
    }

    private void leaveWithoutOwners(@NotNull ProtectedRegion region, @Nullable Party holder,
                                    @NotNull String reason) {
        region.getOwners().clear();
        logger.warning("The title of " + region.getId() + " passed to " + holder + ", but who belongs to"
                + " it could not be read, so the region has no owners yet: " + reason);
    }

    @Override
    public @NotNull CompletableFuture<BuyResult> buy(@NotNull WorldGuardRegion region,
                                                      @NotNull ActorContext ctx,
                                                      @NotNull Party buyer,
                                                      boolean bypassConflict) {
        if (holding.isPaidInto(buyer)) {
            return refuseHoldingAccount();
        }
        UUID placedBy = ctx.player();
        if (placedBy == null) {
            // A caller that holds a future expects every failure there, not thrown at the call.
            return CompletableFuture.failedFuture(new IllegalStateException("buying needs a player"));
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically transfer ownership before processing payment.
        // executeBuy uses WHERE price IS NOT NULL, preventing races.
        // Serialized per region so nothing else can act on the region while the
        // database names a buyer who has not paid: until the payment or its
        // rollback has finished, that buyer is the stored titleholder.
        return serializeRegion(region, () -> new BuyResult.NoFreeholdContract(regionId), current -> reserveThenPay(
                "the purchase of " + regionId + " by " + buyer,
                () -> {
                    RealtyBackend.BuyResult result = realtyApi.executeBuy(regionId, worldId, ctx, buyer, bypassConflict);
                    if (!(result instanceof RealtyBackend.BuyResult.Success reserved)) {
                        return nothingWritten(result);
                    }
                    try {
                        return titleRead(result, regionId, worldId, buyer);
                    } catch (RuntimeException ex) {
                        // Nothing is paid yet, so the buyer must not keep the title.
                        realtyApi.rollbackBuy(regionId, worldId, buyer, reserved);
                        throw ex;
                    }
                },
                written -> written.result() instanceof RealtyBackend.BuyResult.Success reserved
                        ? () -> realtyApi.rollbackBuy(regionId, worldId, buyer, reserved) : null,
                written -> switch (written.result()) {
                    case RealtyBackend.BuyResult.Success success ->
                            handleBuyPayment(current, regionId, worldId, buyer, placedBy, success, written);
                    case RealtyBackend.BuyResult.NotAuthorizedToSpend ignored ->
                            CompletableFuture.completedFuture(new BuyResult.NotAuthorizedToSpend(buyer));
                    case RealtyBackend.BuyResult.NoFreeholdContract ignored ->
                            CompletableFuture.completedFuture(new BuyResult.NoFreeholdContract(regionId));
                    case RealtyBackend.BuyResult.NotForFreehold ignored ->
                            CompletableFuture.completedFuture(new BuyResult.NotForSale(regionId));
                    case RealtyBackend.BuyResult.IsAuthority ignored ->
                            CompletableFuture.completedFuture(new BuyResult.IsAuthority());
                    case RealtyBackend.BuyResult.IsTitleHolder ignored ->
                            CompletableFuture.completedFuture(new BuyResult.IsTitleHolder());
                    case RealtyBackend.BuyResult.UpdateFailed ignored ->
                            CompletableFuture.completedFuture(new BuyResult.TransferFailed(regionId));
                }, BuyResult.Error::new));
    }

    private @NotNull CompletableFuture<BuyResult> handleBuyPayment(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull Party buyer, @NotNull UUID placedBy,
            @NotNull RealtyBackend.BuyResult.Success reserved,
            @NotNull TitleWritten<RealtyBackend.BuyResult> written) {
        Map<String, String> placeholders = written.placeholders();
        double price = reserved.price();
        FeeQuote fees = reserved.fees();
        Party seller = seller(reserved.titleHolder(), reserved.authority());
        // Region is already reserved in DB. Process payment, rollback DB on failure.
        double owed = fees.buyerTotal();
        if (owed > 0) {
            double balance;
            try {
                balance = economyProvider.getBalance(buyer);
            } catch (RuntimeException ex) {
                logger.log(Level.WARNING, "The balance of the buyer of " + regionId + " could not be read", ex);
                return rollbackBuyAsync(regionId, worldId, buyer, reserved)
                        .thenApply(ignored -> new BuyResult.Error(String.valueOf(ex.getMessage())));
            }
            if (balance < owed) {
                return rollbackBuyAsync(regionId, worldId, buyer, reserved)
                        .thenApply(ignored -> new BuyResult.InsufficientFunds(owed, balance));
            }
            PaymentResult result = payBuy(regionId, buyer, placedBy, seller, fees);
            if (result instanceof PaymentResult.Failure failure) {
                return rollbackBuyAsync(regionId, worldId, buyer, reserved)
                        .thenApply(ignored -> new BuyResult.PaymentFailed(failure.errorMessage()));
            }
        }
        ProtectedRegion protectedRegion = region.region();
        giveOwners(protectedRegion, buyer, written.owners());
        protectedRegion.getMembers().clear();
        regionProfileService.applyFlags(region, RegionState.SOLD, placeholders);
        signTextApplicator.updateLoadedSigns(region.world(), regionId,
                RegionState.SOLD, placeholders);
        updateChildLandlords(regionId, region.world(), buyer);
        BuyResult success = new BuyResult.Success(price, regionId, reserved.titleHolder(), fees);
        // Within the region's turn, so nothing acts on it before its fees are cleaned up.
        return CompletableFuture.runAsync(
                () -> {
                    clearAccess(regionId, worldId);
                    realtyApi.recordBuyFees(regionId, worldId, buyer, placedBy, seller, fees);
                }, afterPaymentExec
        ).handle((ignored, ex) -> {
            if (ex != null) {
                // The money has moved and the buyer owns the region; only the record is missing.
                logger.log(Level.SEVERE, "The buy of " + regionId + " by " + buyer + " was paid, but its fees"
                        + " could not be recorded: " + describeQuote(seller, fees), ex);
            }
            return success;
        });
    }

    /**
     * Pays a buy in one go: the seller their proceeds, then each fee recipient their line. A buy has
     * no instalments, so nothing goes through the holding account. If a transfer fails, the ones
     * already made are reversed, last first.
     */
    private @NotNull PaymentResult payBuy(@NotNull String regionId, @NotNull Party buyer, @NotNull UUID placedBy,
                                          @NotNull Party seller, @NotNull FeeQuote fees) {
        List<Map.Entry<Party, Double>> payments = new ArrayList<>();
        List<String> messages = new ArrayList<>();
        payments.add(Map.entry(seller, fees.sellerReceives()));
        messages.add("Plot Purchase: " + regionId);
        for (FeeLine line : fees.lines()) {
            payments.add(Map.entry(line.recipient(), line.amount()));
            messages.add("Plot Purchase fee (" + line.source() + "): " + regionId);
        }
        List<Map.Entry<Party, Double>> made = new ArrayList<>();
        for (int i = 0; i < payments.size(); i++) {
            Map.Entry<Party, Double> payment = payments.get(i);
            if (payment.getValue() <= 0) {
                continue;
            }
            PaymentResult result;
            try {
                result = economyProvider.transfer(buyer, payment.getKey(), payment.getValue(), messages.get(i),
                        placedBy);
            } catch (RuntimeException ex) {
                // The transfers already made must still be reversed and the reservation rolled back.
                logger.log(Level.WARNING, "A transfer for the buy of " + regionId + " threw", ex);
                result = new PaymentResult.Failure(ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
            if (result instanceof PaymentResult.Failure) {
                reverseBuy(regionId, buyer, placedBy, made);
                return result;
            }
            made.add(payment);
        }
        return new PaymentResult.Success();
    }

    private void reverseBuy(@NotNull String regionId, @NotNull Party buyer, @NotNull UUID placedBy,
                            @NotNull List<Map.Entry<Party, Double>> made) {
        for (int i = made.size() - 1; i >= 0; i--) {
            Map.Entry<Party, Double> payment = made.get(i);
            PaymentResult reversal;
            try {
                reversal = economyProvider.transfer(payment.getKey(), buyer, payment.getValue(),
                        "Plot Purchase reversal: " + regionId, placedBy);
            } catch (RuntimeException ex) {
                reversal = new PaymentResult.Failure(ex.getMessage() != null ? ex.getMessage() : ex.toString());
            }
            if (reversal instanceof PaymentResult.Failure failure) {
                logger.severe("A failed buy of " + regionId + " could not be reversed (" + failure.errorMessage()
                        + "): " + payment.getKey() + " still holds " + CurrencyFormatter.format(payment.getValue())
                        + " paid by " + buyer + ". Return it by hand.");
            }
        }
    }

    private static @NotNull String describeQuote(@NotNull Party seller, @NotNull FeeQuote fees) {
        StringBuilder text = new StringBuilder(CurrencyFormatter.format(fees.sellerReceives()))
                .append(" to the seller ").append(seller);
        for (FeeLine line : fees.lines()) {
            text.append(", ").append(CurrencyFormatter.format(line.amount())).append(" (").append(line.source())
                    .append(") to ").append(line.recipient());
        }
        return text.toString();
    }

    /**
     * Who an instalment is paid to: under the old rules the seller, else the holding account, or
     * empty when it cannot be used, so the payment waits with its deadline paused.
     */
    private @NotNull Optional<Party> instalmentRecipient(boolean oldRules, @Nullable Party titleHolder,
                                                         @NotNull Party authority) {
        if (oldRules) {
            return Optional.of(seller(titleHolder, authority));
        }
        return holding.usable() instanceof HoldingAccount.Usable usable
                ? Optional.of(usable.party())
                : Optional.empty();
    }

    /** Pays out the completed sale's lines from the holding account, without holding up the buyer. */
    private void payOutInBackground() {
        CompletableFuture.runAsync(settlement::payOutDue, executorState.dbExec()).exceptionally(ex -> {
            logger.log(Level.SEVERE, "The sale payouts failed to run; they will be tried again", ex);
            return null;
        });
    }

    /**
     * Who is paid for a freehold: its titleholder, or its authority when nobody holds the title.
     */
    private static @NotNull Party seller(@Nullable Party titleHolder, @NotNull Party authority) {
        return titleHolder != null ? titleHolder : authority;
    }

    private @NotNull CompletableFuture<Void> rollbackBuyAsync(@NotNull String regionId,
                                                               @NotNull UUID worldId,
                                                               @NotNull Party buyer,
                                                               @NotNull RealtyBackend.BuyResult.Success reserved) {
        return CompletableFuture.runAsync(
                () -> realtyApi.rollbackBuy(regionId, worldId, buyer, reserved),
                afterPaymentExec);
    }

    @Override
    public @NotNull CompletableFuture<RentResult> rent(@NotNull WorldGuardRegion region,
                                                        @NotNull UUID tenantId) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically reserve the region before processing payment.
        // rentRegion uses WHERE tenantId IS NULL, preventing races.
        // Serialized per region so the DB reservation and payment cannot
        // interleave with a concurrent extend/unrent on the same lease.
        return serializeRegion(region, () -> new RentResult.NoLeaseholdContract(regionId), current -> reserveThenPay(
                "the tenancy of " + regionId + " by " + tenantId,
                () -> {
                    RealtyBackend.RentResult result = realtyApi.rentRegion(regionId, worldId, tenantId);
                    if (result instanceof RealtyBackend.RentResult.Success reserved) {
                        try {
                            return Map.entry(result, realtyApi.getRegionPlaceholders(regionId, worldId));
                        } catch (RuntimeException ex) {
                            // Nothing is paid yet, so the tenant must not keep what was reserved.
                            realtyApi.rollbackRent(regionId, worldId, tenantId, reserved);
                            throw ex;
                        }
                    }
                    return Map.<RealtyBackend.RentResult, Map<String, String>>entry(result, Map.of());
                },
                entry -> entry.getKey() instanceof RealtyBackend.RentResult.Success reserved
                        ? () -> realtyApi.rollbackRent(regionId, worldId, tenantId, reserved) : null,
                entry -> switch (entry.getKey()) {
                    case RealtyBackend.RentResult.Success success ->
                            handleRentPayment(current, regionId, worldId, tenantId, success, entry.getValue());
                    case RealtyBackend.RentResult.NoLeaseholdContract ignored ->
                            CompletableFuture.completedFuture(new RentResult.NoLeaseholdContract(regionId));
                    case RealtyBackend.RentResult.AlreadyOccupied ignored ->
                            CompletableFuture.completedFuture(new RentResult.AlreadyOccupied(regionId));
                    case RealtyBackend.RentResult.NotAcceptingTenants ignored ->
                            CompletableFuture.completedFuture(new RentResult.NotAcceptingTenants(regionId));
                    case RealtyBackend.RentResult.UpdateFailed ignored ->
                            CompletableFuture.completedFuture(new RentResult.UpdateFailed(regionId));
                }, RentResult.Error::new));
    }

    private @NotNull CompletableFuture<RentResult> handleRentPayment(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull UUID tenantId,
            @NotNull RealtyBackend.RentResult.Success reserved,
            @NotNull Map<String, String> placeholders) {
        double price = reserved.price();
        // Region is already reserved in DB. Process payment, rollback DB on failure.
        if (price > 0) {
            double balance;
            try {
                balance = economyProvider.getBalance(Party.personal(tenantId));
            } catch (RuntimeException ex) {
                logger.log(Level.WARNING, "The balance of the tenant of " + regionId + " could not be read", ex);
                return rollbackRentAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new RentResult.Error(String.valueOf(ex.getMessage())));
            }
            if (balance < price) {
                return rollbackRentAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new RentResult.InsufficientFunds(price, balance));
            }
            PaymentResult result = transferForLease(Party.personal(tenantId), reserved.landlord(), price,
                    "Rental Payment: " + regionId, tenantId);
            if (result instanceof PaymentResult.Failure failure) {
                return rollbackRentAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new RentResult.PaymentFailed(failure.errorMessage()));
            }
        }
        ProtectedRegion protectedRegion = region.region();
        protectedRegion.getOwners().clear();
        protectedRegion.getMembers().clear();
        protectedRegion.getOwners().addPlayer(tenantId);
        regionProfileService.applyFlags(region, RegionState.LEASED, placeholders);
        signTextApplicator.updateLoadedSigns(region.world(), regionId,
                RegionState.LEASED, placeholders);
        RentResult success = new RentResult.Success(price, reserved.durationSeconds(),
                regionId, reserved.landlord());
        return CompletableFuture.runAsync(() -> clearAccess(regionId, worldId), afterPaymentExec)
                .thenApply(ignored -> success);
    }

    /** Pays a rent, an extension or a refund. A transfer that throws is a failure, so that the lease is rolled back. */
    private @NotNull PaymentResult transferForLease(@NotNull Party from, @NotNull Party to, double amount,
                                                    @NotNull String ledgerMessage, @NotNull UUID tenantId) {
        try {
            return economyProvider.transfer(from, to, amount, ledgerMessage, tenantId);
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "A transfer threw: " + ledgerMessage, ex);
            return new PaymentResult.Failure(ex.getMessage() != null ? ex.getMessage() : ex.toString());
        }
    }

    private @NotNull CompletableFuture<Void> rollbackRentAsync(@NotNull String regionId,
                                                                @NotNull UUID worldId,
                                                                @NotNull UUID tenantId,
                                                                @NotNull RealtyBackend.RentResult.Success reserved) {
        return CompletableFuture.runAsync(
                () -> realtyApi.rollbackRent(regionId, worldId, tenantId, reserved),
                afterPaymentExec);
    }

    @Override
    public @NotNull CompletableFuture<UnrentResult> unrent(@NotNull WorldGuardRegion region,
                                                            @NotNull UUID tenantId) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically clear the tenant with WHERE tenantId = #{tenantId}
        // guard, then process the refund. Rollback DB if refund fails.
        // Serialized per region so the refund is computed from an endDate that
        // reflects only fully-paid extensions, never one a concurrent extend
        // has committed but not yet paid for.
        return serializeRegion(region, () -> new UnrentResult.NoLeaseholdContract(regionId), current -> reserveThenPay(
                "the end of the tenancy of " + regionId + " by " + tenantId,
                () -> {
                    RealtyBackend.UnrentResult result = realtyApi.unrentRegion(regionId, worldId, tenantId);
                    if (result instanceof RealtyBackend.UnrentResult.Success ended) {
                        try {
                            return Map.entry(result, realtyApi.getRegionPlaceholders(regionId, worldId));
                        } catch (RuntimeException ex) {
                            // Nothing is refunded yet, so the tenant must keep the lease.
                            realtyApi.rollbackUnrent(regionId, worldId, tenantId, ended);
                            throw ex;
                        }
                    }
                    return Map.<RealtyBackend.UnrentResult, Map<String, String>>entry(result, Map.of());
                },
                entry -> entry.getKey() instanceof RealtyBackend.UnrentResult.Success ended
                        ? () -> realtyApi.rollbackUnrent(regionId, worldId, tenantId, ended) : null,
                entry -> switch (entry.getKey()) {
                    case RealtyBackend.UnrentResult.Success success ->
                            handleUnrentRefund(current, regionId, worldId, tenantId, success, entry.getValue());
                    case RealtyBackend.UnrentResult.NoLeaseholdContract ignored ->
                            CompletableFuture.completedFuture(
                                    (UnrentResult) new UnrentResult.NoLeaseholdContract(regionId));
                    case RealtyBackend.UnrentResult.Terminating ignored ->
                            CompletableFuture.completedFuture(
                                    (UnrentResult) new UnrentResult.Terminating(regionId));
                    case RealtyBackend.UnrentResult.UpdateFailed ignored ->
                            CompletableFuture.completedFuture(
                                    (UnrentResult) new UnrentResult.UpdateFailed(regionId));
                }, UnrentResult.Error::new));
    }

    private @NotNull CompletableFuture<UnrentResult> handleUnrentRefund(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull UUID tenantId,
            @NotNull RealtyBackend.UnrentResult.Success success,
            @NotNull Map<String, String> placeholders) {
        double refund = success.refund();
        // Tenant is already cleared in DB. Process refund, rollback DB on failure.
        if (refund > 0) {
            PaymentResult result = transferForLease(success.landlord(), Party.personal(tenantId), refund,
                    "Early Lease Termination Refund: " + regionId, tenantId);
            if (result instanceof PaymentResult.Failure failure) {
                return rollbackUnrentAsync(regionId, worldId, tenantId, success)
                        .thenApply(ignored -> new UnrentResult.RefundFailed(failure.errorMessage()));
            }
        }
        ProtectedRegion protectedRegion = region.region();
        protectedRegion.getOwners().clear();
        protectedRegion.getMembers().clear();
        regionProfileService.applyFlags(region, RegionState.FOR_LEASE, placeholders);
        signTextApplicator.updateLoadedSigns(region.world(), regionId,
                RegionState.FOR_LEASE, placeholders);
        UnrentResult ended = new UnrentResult.Success(refund, regionId, success.landlord());
        return CompletableFuture.runAsync(() -> clearAccess(regionId, worldId), afterPaymentExec)
                .thenApply(ignored -> ended);
    }

    private @NotNull CompletableFuture<Void> rollbackUnrentAsync(@NotNull String regionId,
                                                                  @NotNull UUID worldId,
                                                                  @NotNull UUID tenantId,
                                                                  @NotNull RealtyBackend.UnrentResult.Success ended) {
        return CompletableFuture.runAsync(
                () -> realtyApi.rollbackUnrent(regionId, worldId, tenantId, ended),
                afterPaymentExec);
    }

    @Override
    public @NotNull CompletableFuture<ExtendResult> extend(@NotNull WorldGuardRegion region,
                                                            @NotNull UUID tenantId) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically extend the lease before processing payment.
        // renewLeasehold uses WHERE currentMaxExtensions < maxExtensions AND tenantId = ?, preventing races.
        // Serialized per region so the committed endDate extension and its
        // payment cannot interleave with a concurrent unrent on the same lease.
        return serializeRegion(region, () -> new ExtendResult.NoLeaseholdContract(regionId), current -> reserveThenPay(
                "the extension of the lease of " + regionId + " by " + tenantId,
                () -> {
                    RealtyBackend.RenewLeaseholdResult result = realtyApi.renewLeasehold(regionId, worldId, tenantId);
                    if (result instanceof RealtyBackend.RenewLeaseholdResult.Success reserved) {
                        try {
                            return Map.entry(result, realtyApi.getRegionPlaceholders(regionId, worldId));
                        } catch (RuntimeException ex) {
                            // Nothing is paid yet, so the tenant must not keep what was reserved.
                            realtyApi.rollbackRenewLeasehold(regionId, worldId, tenantId, reserved);
                            throw ex;
                        }
                    }
                    return Map.<RealtyBackend.RenewLeaseholdResult, Map<String, String>>entry(result, Map.of());
                },
                entry -> entry.getKey() instanceof RealtyBackend.RenewLeaseholdResult.Success reserved
                        ? () -> realtyApi.rollbackRenewLeasehold(regionId, worldId, tenantId, reserved) : null,
                entry -> switch (entry.getKey()) {
                    case RealtyBackend.RenewLeaseholdResult.Success success ->
                            handleExtendPayment(current, regionId, worldId, tenantId, success, entry.getValue());
                    case RealtyBackend.RenewLeaseholdResult.NoLeaseholdContract ignored ->
                            CompletableFuture.completedFuture(new ExtendResult.NoLeaseholdContract(regionId));
                    case RealtyBackend.RenewLeaseholdResult.NoExtensionsRemaining ignored ->
                            CompletableFuture.completedFuture(new ExtendResult.NoExtensionsRemaining(regionId));
                    case RealtyBackend.RenewLeaseholdResult.Terminating ignored ->
                            CompletableFuture.completedFuture(new ExtendResult.Terminating(regionId));
                    case RealtyBackend.RenewLeaseholdResult.UpdateFailed ignored ->
                            CompletableFuture.completedFuture(new ExtendResult.UpdateFailed(regionId));
                }, ExtendResult.Error::new));
    }

    private @NotNull CompletableFuture<ExtendResult> handleExtendPayment(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull UUID tenantId,
            @NotNull RealtyBackend.RenewLeaseholdResult.Success reserved,
            @NotNull Map<String, String> placeholders) {
        double price = reserved.price();
        // Lease is already extended in DB. Process payment, rollback DB on failure.
        if (price > 0) {
            double balance;
            try {
                balance = economyProvider.getBalance(Party.personal(tenantId));
            } catch (RuntimeException ex) {
                logger.log(Level.WARNING, "The balance of the tenant of " + regionId + " could not be read", ex);
                return rollbackExtendAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new ExtendResult.Error(String.valueOf(ex.getMessage())));
            }
            if (balance < price) {
                return rollbackExtendAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new ExtendResult.InsufficientFunds(price, balance));
            }
            PaymentResult result = transferForLease(Party.personal(tenantId), reserved.landlord(), price,
                    "Lease Extension Payment: " + regionId, tenantId);
            if (result instanceof PaymentResult.Failure failure) {
                return rollbackExtendAsync(regionId, worldId, tenantId, reserved)
                        .thenApply(ignored -> new ExtendResult.PaymentFailed(failure.errorMessage()));
            }
        }
        // The state stays LEASED, but a flag value can show the new end date through placeholders.
        regionProfileService.applyFlags(region, RegionState.LEASED, placeholders);
        signTextApplicator.updateLoadedSigns(region.world(), regionId,
                RegionState.LEASED, placeholders);
        return CompletableFuture.completedFuture(
                new ExtendResult.Success(price, regionId));
    }

    private @NotNull CompletableFuture<Void> rollbackExtendAsync(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull UUID tenantId,
            @NotNull RealtyBackend.RenewLeaseholdResult.Success reserved) {
        return CompletableFuture.runAsync(
                () -> realtyApi.rollbackRenewLeasehold(regionId, worldId, tenantId, reserved),
                afterPaymentExec);
    }

    // --- Terminate (with notice) ---

    /** Computed plan for an early termination; {@code failure} is non-null when the operation should abort. */
    private record TerminationPlan(@Nullable TerminateResult failure,
                                   @Nullable String role,
                                   @Nullable Party landlord, @Nullable UUID tenantId,
                                   double charge,
                                   @Nullable java.time.LocalDateTime newEndDate,
                                   @Nullable java.time.LocalDateTime effectiveEnd) {
        static TerminationPlan fail(@NotNull TerminateResult result) {
            return new TerminationPlan(result, null, null, null, 0, null, null);
        }
    }

    @Override
    public @NotNull CompletableFuture<TerminateResult> terminate(@NotNull WorldGuardRegion region,
                                                                 @NotNull ActorContext ctx,
                                                                 boolean immediate) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // Serialized per region: the read→charge→commit sequence cannot interleave with a concurrent
        // extend/unrent/terminate on the same lease.
        return serializeRegion(region, () -> new TerminateResult.NoLeaseholdContract(regionId),
                _ -> terminateHoldingQueue(regionId, worldId, ctx, immediate));
    }

    /** {@link #terminate} for a caller that already holds the region's queue, such as a subregion delete. */
    private @NotNull CompletableFuture<TerminateResult> terminateHoldingQueue(@NotNull String regionId,
                                                                             @NotNull UUID worldId,
                                                                             @NotNull ActorContext ctx,
                                                                             boolean immediate) {
        long noticeSeconds = immediate ? 0L : terminationNoticeSeconds.getAsLong();
        return CompletableFuture.supplyAsync(
                () -> computeTerminationPlan(regionId, realtyApi.getLeaseholdContract(regionId, worldId),
                        ctx, noticeSeconds),
                executorState.dbExec()
        ).thenComposeAsync(plan -> {
            if (plan.failure() != null) {
                return CompletableFuture.completedFuture(plan.failure());
            }
            // A tenant pays for any whole extensions needed to cover the notice; a landlord does not.
            if (plan.charge() > 0) {
                double balance = economyProvider.getBalance(Party.personal(plan.tenantId()));
                if (balance < plan.charge()) {
                    return CompletableFuture.completedFuture(
                            (TerminateResult) new TerminateResult.InsufficientFunds(plan.charge(), balance));
                }
                PaymentResult payment = economyProvider.transfer(Party.personal(plan.tenantId()), plan.landlord(),
                        plan.charge(), "Lease Termination Notice: " + regionId, ctx.player());
                if (payment instanceof PaymentResult.Failure failure) {
                    return CompletableFuture.completedFuture(
                            (TerminateResult) new TerminateResult.PaymentFailed(failure.errorMessage()));
                }
            }
            return CompletableFuture.supplyAsync(
                    () -> realtyApi.terminateLease(regionId, worldId, plan.newEndDate(),
                            plan.effectiveEnd(), plan.role()),
                    plan.charge() > 0 ? afterPaymentExec : executorState.dbExec()
            ).thenApplyAsync(backend -> {
                if (backend instanceof RealtyBackend.TerminateLeaseholdResult.Success) {
                    return (TerminateResult) new TerminateResult.Success(regionId, plan.effectiveEnd(),
                            plan.charge(), plan.landlord(), Party.personal(plan.tenantId()), plan.role());
                }
                // Should not happen under the per-region lock; refund any charge defensively.
                if (plan.charge() > 0) {
                    economyProvider.transfer(plan.landlord(), Party.personal(plan.tenantId()), plan.charge(),
                            "Lease Termination Refund: " + regionId, ctx.player());
                }
                return (TerminateResult) new TerminateResult.UpdateFailed(regionId);
            }, executorState.mainThreadExec());
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return new TerminateResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    private @NotNull TerminationPlan computeTerminationPlan(
            @NotNull String regionId,
            @Nullable io.github.md5sha256.realty.database.entity.LeaseholdContractEntity lease,
            @NotNull ActorContext ctx, long noticeSeconds) {
        if (lease == null) {
            return TerminationPlan.fail(new TerminateResult.NoLeaseholdContract(regionId));
        }
        if (lease.tenantId() == null) {
            return TerminationPlan.fail(new TerminateResult.NotOccupied(regionId));
        }
        if (lease.terminationEffectiveDate() != null) {
            return TerminationPlan.fail(new TerminateResult.AlreadyTerminating(regionId));
        }
        // Derive the initiating role: the tenant first, then a manager of the landlord. An admin
        // (bypass) acts as the landlord (no charge).
        String role;
        if (lease.tenantId().equals(ctx.player())) {
            role = LeaseholdRoles.TENANT;
        } else if (ctx.mayManage(lease.landlord())) {
            role = LeaseholdRoles.LANDLORD;
        } else {
            return TerminationPlan.fail(new TerminateResult.NotAuthorized(regionId));
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.LocalDateTime effectiveEnd = now.plusSeconds(noticeSeconds);
        java.time.LocalDateTime currentEnd = lease.endDate() != null ? lease.endDate() : now;
        double charge = 0;
        java.time.LocalDateTime newEndDate;
        if (LeaseholdRoles.TENANT.equals(role) && currentEnd.isBefore(effectiveEnd)) {
            // Notice runs past the paid term: charge whole extensions to cover it (overrides the cap).
            long gapSeconds = java.time.Duration.between(currentEnd, effectiveEnd).getSeconds();
            long duration = lease.durationSeconds();
            long extensions = (gapSeconds + duration - 1) / duration;
            charge = extensions * lease.price();
            newEndDate = currentEnd.plusSeconds(extensions * duration);
        } else {
            // Landlord (no charge) or tenant already paid through the notice: end no earlier than the
            // notice date, never before the already-paid term.
            newEndDate = currentEnd.isAfter(effectiveEnd) ? currentEnd : effectiveEnd;
        }
        return new TerminationPlan(null, role, lease.landlord(), lease.tenantId(), charge, newEndDate, effectiveEnd);
    }

    @Override
    public @NotNull CompletableFuture<PayBidResult> payBid(@NotNull WorldGuardRegion region,
                                                            @NotNull ActorContext ctx,
                                                            @NotNull Party bidder,
                                                            double requested) {
        // Money moves in whole cents: what is counted is exactly what is transferred.
        double amount = Money.cents(requested);
        if (amount <= 0) {
            return CompletableFuture.completedFuture(new PayBidResult.InvalidAmount(requested));
        }
        UUID placedBy = ctx.requirePlayer();
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically update payment record before withdrawing economy.
        // payBid uses optimistic locking on currentPayment, preventing races.
        // Serialized per region so the scheduler never finishes a sale whose final payment is
        // counted but whose transfer has not yet run; see finishPendingSales.
        return serializeRegion(region, () -> new PayBidResult.NoPaymentRecord(regionId), current -> reserveThenPay(
                "an instalment for " + regionId + " by " + bidder,
                () -> realtyApi.payBid(regionId, worldId, ctx, bidder, amount),
                result -> result instanceof RealtyBackend.PayBidResult.Success
                        || result instanceof RealtyBackend.PayBidResult.FullyPaid
                        ? () -> realtyApi.rollbackPayBid(regionId, worldId, bidder, amount) : null,
                result -> switch (result) {
                    case RealtyBackend.PayBidResult.Success success ->
                            handlePayBidPayment(current, regionId, worldId, bidder, placedBy, amount, success);
                    case RealtyBackend.PayBidResult.FullyPaid fullyPaid ->
                            handlePayBidFullyPaid(current, regionId, worldId, bidder, placedBy, amount, fullyPaid);
                    case RealtyBackend.PayBidResult.NotAuthorizedToSpend ignored ->
                            CompletableFuture.completedFuture(
                                    (PayBidResult) new PayBidResult.NotAuthorizedToSpend(bidder));
                    case RealtyBackend.PayBidResult.NoPaymentRecord ignored ->
                            CompletableFuture.completedFuture(
                                    (PayBidResult) new PayBidResult.NoPaymentRecord(regionId));
                    case RealtyBackend.PayBidResult.PaymentExpired ignored ->
                            CompletableFuture.completedFuture(
                                    (PayBidResult) new PayBidResult.PaymentExpired(regionId));
                    case RealtyBackend.PayBidResult.InvalidAmount ignored ->
                            CompletableFuture.completedFuture((PayBidResult) new PayBidResult.InvalidAmount(requested));
                    case RealtyBackend.PayBidResult.PaymentInProgress ignored ->
                            CompletableFuture.completedFuture(
                                    (PayBidResult) new PayBidResult.PaymentFailed(PAYMENT_IN_PROGRESS));
                    case RealtyBackend.PayBidResult.ExceedsAmountOwed exceeds ->
                            CompletableFuture.completedFuture(
                                    (PayBidResult) new PayBidResult.ExceedsAmountOwed(amount,
                                            exceeds.amountOwed(), regionId));
                }, PayBidResult.Error::new));
    }

    private @NotNull CompletableFuture<PayBidResult> handlePayBidPayment(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull Party bidder, @NotNull UUID placedBy, double amount,
            @NotNull RealtyBackend.PayBidResult.Success success) {
        double balance = economyProvider.getBalance(bidder);
        if (balance < amount) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.InsufficientFunds(balance));
        }
        Optional<Party> recipient = instalmentRecipient(success.oldRules(), success.titleHolder(),
                success.authority());
        if (recipient.isEmpty()) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.HoldingPaused(regionId));
        }
        PaymentResult result = economyProvider.transferAuctionProceeds(
                bidder, recipient.get(), amount,
                "Auction Bid Payment (partial): " + regionId, placedBy);
        if (result instanceof PaymentResult.Failure failure) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.PaymentFailed(failure.errorMessage()));
        }
        String unconfirmed = confirm(RealtyBackend.PendingFinalize.Kind.BID, regionId, worldId, bidder, placedBy, amount,
                success.oldRules());
        if (unconfirmed != null) {
            return CompletableFuture.completedFuture(new PayBidResult.PaymentFailed(unconfirmed));
        }
        return CompletableFuture.completedFuture(
                new PayBidResult.Success(amount, success.newTotal(), success.remaining(), regionId));
    }

    private @NotNull CompletableFuture<PayBidResult> handlePayBidFullyPaid(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull Party bidder, @NotNull UUID placedBy, double amount,
            @NotNull RealtyBackend.PayBidResult.FullyPaid fullyPaid) {
        double balance = economyProvider.getBalance(bidder);
        if (balance < amount) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.InsufficientFunds(balance));
        }
        Optional<Party> recipient = instalmentRecipient(fullyPaid.oldRules(), fullyPaid.titleHolder(),
                fullyPaid.authority());
        if (recipient.isEmpty()) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.HoldingPaused(regionId));
        }
        PaymentResult result = economyProvider.transferAuctionProceeds(
                bidder, recipient.get(), amount,
                "Auction Bid Payment (final): " + regionId, placedBy);
        if (result instanceof PaymentResult.Failure failure) {
            return rollbackPayBidAsync(regionId, worldId, bidder, amount)
                    .thenApply(ignored -> new PayBidResult.PaymentFailed(failure.errorMessage()));
        }
        String unconfirmed = confirm(RealtyBackend.PendingFinalize.Kind.BID, regionId, worldId, bidder, placedBy, amount,
                fullyPaid.oldRules());
        if (unconfirmed != null) {
            return CompletableFuture.completedFuture(new PayBidResult.PaymentFailed(unconfirmed));
        }
        // Money has cleared — now (and only now) commit the ownership transfer.
        if (!finalized(RealtyBackend.PendingFinalize.Kind.BID, regionId, worldId, bidder, amount,
                fullyPaid.oldRules(), true)) {
            // The scheduler finishes it, under either rules.
            return CompletableFuture.completedFuture(
                    new PayBidResult.FinalizePending(amount, regionId, fullyPaid.oldRules()));
        }
        return CompletableFuture.supplyAsync(
                () -> titleWritten(fullyPaid, regionId, worldId, bidder), afterPaymentExec
        ).thenApplyAsync(written -> {
            completeSale(region, RealtyBackend.PendingFinalize.Kind.BID, bidder, fullyPaid.titleHolder(),
                    fullyPaid.fees().price(), fullyPaid.fees(), !fullyPaid.oldRules(), written);
            return new PayBidResult.FullyPaid(amount, regionId, fullyPaid.titleHolder(), fullyPaid.fees());
        }, executorState.mainThreadExec());
    }

    private @NotNull CompletableFuture<Void> rollbackPayBidAsync(@NotNull String regionId,
                                                                   @NotNull UUID worldId,
                                                                   @NotNull Party bidder,
                                                                   double amount) {
        return CompletableFuture.runAsync(() -> {
            try {
                realtyApi.rollbackPayBid(regionId, worldId, bidder, amount);
            } catch (RuntimeException ex) {
                logger.log(Level.SEVERE, "An instalment of " + CurrencyFormatter.format(amount) + " by " + bidder
                        + " for " + regionId + " did not move, but dropping it failed. It stays pending and"
                        + " will be reported as stuck; the money was not taken, so clear it without crediting it.",
                        ex);
                throw ex;
            }
        }, afterPaymentExec);
    }

    @Override
    public @NotNull CompletableFuture<PayOfferResult> payOffer(@NotNull WorldGuardRegion region,
                                                                @NotNull ActorContext ctx,
                                                                @NotNull Party offerer,
                                                                double requested) {
        // Money moves in whole cents: what is counted is exactly what is transferred.
        double amount = Money.cents(requested);
        if (amount <= 0) {
            return CompletableFuture.completedFuture(new PayOfferResult.InvalidAmount(requested));
        }
        UUID placedBy = ctx.requirePlayer();
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // DB-first: atomically update payment record before withdrawing economy.
        // payOffer uses optimistic locking on currentPayment, preventing races.
        // Serialized per region so the scheduler never finishes a sale whose final payment is
        // counted but whose transfer has not yet run; see finishPendingSales.
        return serializeRegion(region, () -> new PayOfferResult.NoPaymentRecord(regionId), current -> reserveThenPay(
                "an instalment for " + regionId + " by " + offerer,
                () -> realtyApi.payOffer(regionId, worldId, ctx, offerer, amount),
                result -> result instanceof RealtyBackend.PayOfferResult.Success
                        || result instanceof RealtyBackend.PayOfferResult.FullyPaid
                        ? () -> realtyApi.rollbackPayOffer(regionId, worldId, offerer, amount) : null,
                result -> switch (result) {
                    case RealtyBackend.PayOfferResult.Success success ->
                            handlePayOfferPayment(current, regionId, worldId, offerer, placedBy, amount, success);
                    case RealtyBackend.PayOfferResult.FullyPaid fullyPaid ->
                            handlePayOfferFullyPaid(current, regionId, worldId, offerer, placedBy, amount, fullyPaid);
                    case RealtyBackend.PayOfferResult.NotAuthorizedToSpend ignored ->
                            CompletableFuture.completedFuture(
                                    (PayOfferResult) new PayOfferResult.NotAuthorizedToSpend(offerer));
                    case RealtyBackend.PayOfferResult.NoPaymentRecord ignored ->
                            CompletableFuture.completedFuture(
                                    (PayOfferResult) new PayOfferResult.NoPaymentRecord(regionId));
                    case RealtyBackend.PayOfferResult.PaymentExpired ignored ->
                            CompletableFuture.completedFuture(
                                    (PayOfferResult) new PayOfferResult.PaymentExpired(regionId));
                    case RealtyBackend.PayOfferResult.InvalidAmount ignored ->
                            CompletableFuture.completedFuture((PayOfferResult) new PayOfferResult.InvalidAmount(requested));
                    case RealtyBackend.PayOfferResult.PaymentInProgress ignored ->
                            CompletableFuture.completedFuture(
                                    (PayOfferResult) new PayOfferResult.PaymentFailed(PAYMENT_IN_PROGRESS));
                    case RealtyBackend.PayOfferResult.ExceedsAmountOwed exceeds ->
                            CompletableFuture.completedFuture(
                                    (PayOfferResult) new PayOfferResult.ExceedsAmountOwed(amount,
                                            exceeds.amountOwed(), regionId));
                }, PayOfferResult.Error::new));
    }

    private @NotNull CompletableFuture<PayOfferResult> handlePayOfferPayment(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull Party offerer, @NotNull UUID placedBy, double amount,
            @NotNull RealtyBackend.PayOfferResult.Success success) {
        double balance = economyProvider.getBalance(offerer);
        if (balance < amount) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.InsufficientFunds(balance));
        }
        Optional<Party> recipient = instalmentRecipient(success.oldRules(), success.titleHolder(),
                success.authority());
        if (recipient.isEmpty()) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.HoldingPaused(regionId));
        }
        PaymentResult result = economyProvider.transfer(
                offerer, recipient.get(), amount,
                "Purchase Offer Payment (partial): " + regionId, placedBy);
        if (result instanceof PaymentResult.Failure failure) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.PaymentFailed(failure.errorMessage()));
        }
        String unconfirmed = confirm(RealtyBackend.PendingFinalize.Kind.OFFER, regionId, worldId, offerer, placedBy, amount,
                success.oldRules());
        if (unconfirmed != null) {
            return CompletableFuture.completedFuture(new PayOfferResult.PaymentFailed(unconfirmed));
        }
        return CompletableFuture.completedFuture(
                new PayOfferResult.Success(amount, success.newTotal(), success.remaining(), regionId));
    }

    private @NotNull CompletableFuture<PayOfferResult> handlePayOfferFullyPaid(
            @NotNull WorldGuardRegion region, @NotNull String regionId,
            @NotNull UUID worldId, @NotNull Party offerer, @NotNull UUID placedBy, double amount,
            @NotNull RealtyBackend.PayOfferResult.FullyPaid fullyPaid) {
        double balance = economyProvider.getBalance(offerer);
        if (balance < amount) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.InsufficientFunds(balance));
        }
        Optional<Party> recipient = instalmentRecipient(fullyPaid.oldRules(), fullyPaid.titleHolder(),
                fullyPaid.authority());
        if (recipient.isEmpty()) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.HoldingPaused(regionId));
        }
        PaymentResult result = economyProvider.transfer(
                offerer, recipient.get(), amount,
                "Purchase Offer Payment (final): " + regionId, placedBy);
        if (result instanceof PaymentResult.Failure failure) {
            return rollbackPayOfferAsync(regionId, worldId, offerer, amount)
                    .thenApply(ignored -> new PayOfferResult.PaymentFailed(failure.errorMessage()));
        }
        String unconfirmed = confirm(RealtyBackend.PendingFinalize.Kind.OFFER, regionId, worldId, offerer, placedBy, amount,
                fullyPaid.oldRules());
        if (unconfirmed != null) {
            return CompletableFuture.completedFuture(new PayOfferResult.PaymentFailed(unconfirmed));
        }
        // Money has cleared — now (and only now) commit the ownership transfer.
        if (!finalized(RealtyBackend.PendingFinalize.Kind.OFFER, regionId, worldId, offerer, amount,
                fullyPaid.oldRules(), true)) {
            return CompletableFuture.completedFuture(
                    new PayOfferResult.FinalizePending(amount, regionId, fullyPaid.oldRules()));
        }
        return CompletableFuture.supplyAsync(
                () -> titleWritten(fullyPaid, regionId, worldId, offerer), afterPaymentExec
        ).thenApplyAsync(written -> {
            completeSale(region, RealtyBackend.PendingFinalize.Kind.OFFER, offerer, fullyPaid.titleHolder(),
                    fullyPaid.fees().price(), fullyPaid.fees(), !fullyPaid.oldRules(), written);
            return new PayOfferResult.FullyPaid(amount, regionId, fullyPaid.titleHolder(), fullyPaid.fees());
        }, executorState.mainThreadExec());
    }

    /**
     * Applies the ownership transfer of a sale whose final payment has been made. A finalize that
     * throws or applies nothing leaves the sale for the scheduler to finish later: under the new
     * rules its money stays held, under the old rules it already went to the seller.
     *
     * @return whether the transfer was applied, so the world may change
     */
    private boolean finalized(@NotNull RealtyBackend.PendingFinalize.Kind kind, @NotNull String regionId,
                              @NotNull UUID worldId, @NotNull Party buyer, double amount, boolean oldRules,
                              boolean live) {
        try {
            if (kind == RealtyBackend.PendingFinalize.Kind.BID
                    ? realtyApi.finalizeBidPurchase(regionId, worldId, buyer)
                    : realtyApi.finalizeOfferPurchase(regionId, worldId, buyer)) {
                return true;
            }
            if (live) {
                logger.severe("The final payment of " + CurrencyFormatter.format(amount) + " by " + buyer
                        + " for " + regionId + " was made, but its sale could not be finalized. "
                        + finishLater(oldRules));
            } else {
                // Normal on the scheduler: the sale was finished, or rolled back, since it was listed.
                logger.fine("The sale of " + regionId + " to " + buyer + " needed no finishing");
            }
        } catch (RuntimeException ex) {
            logger.log(Level.SEVERE, "The final payment of " + CurrencyFormatter.format(amount) + " by " + buyer
                    + " for " + regionId + " was made, but finalizing its sale failed. " + finishLater(oldRules), ex);
        }
        return false;
    }

    /**
     * Confirms an instalment whose money has moved, so that it counts as paid.
     *
     * @return null when confirmed, else what to tell the buyer
     */
    private @Nullable String confirm(@NotNull RealtyBackend.PendingFinalize.Kind kind, @NotNull String regionId,
                                     @NotNull UUID worldId, @NotNull Party buyer, @NotNull UUID placedBy, double amount, boolean oldRules) {
        try {
            boolean confirmed = kind == RealtyBackend.PendingFinalize.Kind.BID
                    ? realtyApi.confirmPayBid(regionId, worldId, buyer, placedBy, amount, oldRules)
                    : realtyApi.confirmPayOffer(regionId, worldId, buyer, placedBy, amount, oldRules);
            if (confirmed) {
                return null;
            }
            // The backend recorded a refund under the new rules, or logged it under the old ones.
            return oldRules
                    ? "the sale ended while your payment went to the seller; an admin will settle it with you"
                    : "the sale ended before your payment arrived; it will be refunded";
        } catch (RuntimeException ex) {
            logger.log(Level.SEVERE, "An instalment of " + CurrencyFormatter.format(amount) + " by " + buyer
                    + " for " + regionId + " was transferred, but recording it failed. It stays pending and will"
                    + " be reported as stuck for an admin; it is not credited or refunded automatically.", ex);
            return "your payment was taken but could not be recorded; an admin has been alerted";
        }
    }

    private static @NotNull String finishLater(boolean oldRules) {
        return oldRules
                ? "The payment began before sale fees and went to the seller; the title will be transferred on"
                        + " the next scheduler run."
                : "The money is held, and the sale will be finished on the next scheduler run.";
    }

    /**
     * The world's side of a finished sale, the same whether it finished on the buyer's final
     * payment or later on the scheduler: the buyer owns the region, its flags and signs show it
     * sold, the seller and fee recipients are paid from the holding account, and the completion
     * event fires. Runs on the main thread.
     */
    private void completeSale(@NotNull WorldGuardRegion region, @NotNull RealtyBackend.PendingFinalize.Kind kind,
                              @NotNull Party buyer, @Nullable Party previousTitleHolder, double amount,
                              @NotNull FeeQuote fees, boolean newRules, @NotNull TitleWritten<?> written) {
        String regionId = region.region().getId();
        ProtectedRegion protectedRegion = region.region();
        Map<String, String> placeholders = written.placeholders();
        giveOwners(protectedRegion, buyer, written.owners());
        protectedRegion.getMembers().clear();
        regionProfileService.applyFlags(region, RegionState.SOLD, placeholders);
        signTextApplicator.updateLoadedSigns(region.world(), regionId, RegionState.SOLD, placeholders);
        updateChildLandlords(regionId, region.world(), buyer);
        if (newRules) {
            // Ownership has moved; the seller and fee recipients are paid from the holding account.
            payOutInBackground();
        }
        if (kind == RealtyBackend.PendingFinalize.Kind.BID) {
            events.fireSync(new AuctionWonPurchaseEvent(region, buyer, previousTitleHolder, amount, fees));
        } else {
            events.fireSync(new OfferPurchaseCompletedEvent(region, buyer, previousTitleHolder, amount, fees));
        }
    }

    /**
     * Finishes the sales paid in full whose finalize failed or never ran, as after a crash between
     * the final transfer and the finalize. Each waits its turn on its region, so a payment still
     * being made is never overtaken. The finalize runs on the database executor, the world changes
     * on the main thread. The completion event carries the sale's price.
     */
    public @NotNull CompletableFuture<Void> finishPendingSales() {
        return CompletableFuture.supplyAsync(realtyApi::listFullyPaidUnfinalized, executorState.dbExec())
                .thenCompose(pending -> CompletableFuture.allOf(pending.stream()
                        .map(this::finishPendingSale)
                        .toArray(CompletableFuture[]::new)))
                .exceptionally(ex -> {
                    logger.log(Level.WARNING, "Could not list the sales paid in full that wait to be finished;"
                            + " they will be looked for again on the next run", ex);
                    return null;
                });
    }

    private @NotNull CompletableFuture<Void> finishPendingSale(@NotNull RealtyBackend.PendingFinalize sale) {
        AtomicBoolean finalizedNow = new AtomicBoolean();
        return serializeByRegion(sale.regionId(), sale.worldId(), () -> CompletableFuture.supplyAsync(() -> {
            if (!finalized(sale.kind(), sale.regionId(), sale.worldId(), sale.buyer(), sale.price(),
                    sale.oldRules(), false)) {
                return null;
            }
            finalizedNow.set(true);
            return titleWritten(sale, sale.regionId(), sale.worldId(), sale.buyer());
        }, executorState.dbExec()).thenAcceptAsync(written -> {
            if (written == null) {
                return;
            }
            WorldGuardRegion region = WorldGuardRegionResolver.resolve(server, sale.worldId(), sale.regionId());
            if (region == null) {
                logger.warning("The sale of " + sale.regionId() + " to " + sale.buyer() + " was finished, but"
                        + " WorldGuard does not know the region, so its owners and signs were not updated.");
                if (!sale.oldRules()) {
                    payOutInBackground();
                }
                return;
            }
            // Under the old rules the seller was paid as the instalments came in: nothing is paid out.
            completeSale(region, sale.kind(), sale.buyer(), sale.titleHolder(), sale.price(), sale.fees(),
                    !sale.oldRules(), written);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            if (finalizedNow.get()) {
                logger.log(Level.SEVERE, "The sale of " + sale.regionId() + " to " + sale.buyer() + " was"
                        + " finalized in the database, but updating the world failed, and that is not retried."
                        + " Check the region's owners and signs; its payouts run on the next scheduler run.", ex);
            } else {
                logger.log(Level.WARNING, "Could not finish the sale of " + sale.regionId() + " to "
                        + sale.buyer() + "; nothing was changed, and it will be tried again", ex);
            }
            return null;
        }));
    }

    private @NotNull CompletableFuture<Void> rollbackPayOfferAsync(@NotNull String regionId,
                                                                     @NotNull UUID worldId,
                                                                     @NotNull Party offerer,
                                                                     double amount) {
        return CompletableFuture.runAsync(() -> {
            try {
                realtyApi.rollbackPayOffer(regionId, worldId, offerer, amount);
            } catch (RuntimeException ex) {
                logger.log(Level.SEVERE, "An instalment of " + CurrencyFormatter.format(amount) + " by " + offerer
                        + " for " + regionId + " did not move, but dropping it failed. It stays pending and"
                        + " will be reported as stuck; the money was not taken, so clear it without crediting it.",
                        ex);
                throw ex;
            }
        }, afterPaymentExec);
    }

    @Override
    public @NotNull CompletableFuture<SetTitleHolderResult> setTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder, @NotNull ActorContext ctx) {
        return writeTitleHolder(region, titleHolder,
                (regionId, worldId, newHolder) -> realtyApi.setTitleHolder(regionId, worldId, newHolder, ctx));
    }

    @Override
    public @NotNull CompletableFuture<SetTitleHolderResult> transferTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder, @NotNull ActorContext ctx) {
        return writeTitleHolder(region, titleHolder,
                (regionId, worldId, newHolder) -> realtyApi.transferTitleHolder(regionId, worldId, newHolder, ctx));
    }

    /** The database write that gives a freehold a new title holder, or none. */
    @FunctionalInterface
    private interface TitleHolderWrite {
        @NotNull RealtyBackend.SetTitleHolderResult write(@NotNull String regionId, @NotNull UUID worldId,
                                                          @Nullable Party titleHolder);
    }

    /**
     * Gives the region a new title holder: {@code write} in the database, then the owners, flags and
     * signs of the region WorldGuard has. Serialized per region: see serializeByRegion for why a
     * write waits its turn.
     */
    private @NotNull CompletableFuture<SetTitleHolderResult> writeTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder, @NotNull TitleHolderWrite write) {
        if (titleHolder != null && holding.isPaidInto(titleHolder)) {
            return refuseHoldingAccount();
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return serializeRegion(region, () -> new SetTitleHolderResult.NoFreeholdContract(regionId), current -> CompletableFuture.supplyAsync(() -> {
            RealtyBackend.SetTitleHolderResult result = write.write(regionId, worldId, titleHolder);
            return result instanceof RealtyBackend.SetTitleHolderResult.Success
                    ? titleWritten(result, regionId, worldId, titleHolder)
                    : nothingWritten(result);
        }, executorState.dbExec()).thenApplyAsync(written -> switch (written.result()) {
            case RealtyBackend.SetTitleHolderResult.Success success -> {
                giveOwners(current.region(), titleHolder, written.owners());
                current.region().getMembers().clear();
                RegionState state = titleHolder != null ? RegionState.SOLD : RegionState.FOR_SALE;
                if (titleHolder != null) {
                    updateChildLandlords(regionId, current.world(), titleHolder);
                }
                regionProfileService.applyFlags(current, state, written.placeholders());
                signTextApplicator.updateLoadedSigns(current.world(), regionId, state, written.placeholders());
                yield (SetTitleHolderResult) new SetTitleHolderResult.Success(
                        success.previousTitleHolder(), regionId);
            }
            case RealtyBackend.SetTitleHolderResult.NoFreeholdContract ignored ->
                    (SetTitleHolderResult) new SetTitleHolderResult.NoFreeholdContract(regionId);
            case RealtyBackend.SetTitleHolderResult.NotAuthorized ignored ->
                    (SetTitleHolderResult) new SetTitleHolderResult.NotAuthorized(regionId);
            case RealtyBackend.SetTitleHolderResult.NoChange ignored ->
                    (SetTitleHolderResult) new SetTitleHolderResult.NoChange(regionId);
            case RealtyBackend.SetTitleHolderResult.SaleInPayment ignored ->
                    (SetTitleHolderResult) new SetTitleHolderResult.SaleInPayment(regionId);
            case RealtyBackend.SetTitleHolderResult.UpdateFailed ignored ->
                    (SetTitleHolderResult) new SetTitleHolderResult.UpdateFailed(regionId);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return new SetTitleHolderResult.Error(String.valueOf(cause.getMessage()));
        }));
    }

    @Override
    public @NotNull CompletableFuture<SetTenantResult> setTenant(
            @NotNull WorldGuardRegion region, @Nullable Party tenant,
            @NotNull ActorContext ctx, boolean vacantOnly) {
        if (!isPlayerOrNobody(tenant)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException(ONLY_PLAYERS));
        }
        UUID tenantId = Party.playerUuidOf(tenant).orElse(null);
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // Serialized per region: see serializeByRegion for why a write waits its turn.
        return serializeRegion(region, () -> new SetTenantResult.NoLeaseholdContract(regionId), current -> CompletableFuture.supplyAsync(() -> {
            RealtyBackend.SetTenantResult result = realtyApi.setTenant(regionId, worldId, tenantId, ctx, vacantOnly);
            if (result instanceof RealtyBackend.SetTenantResult.Success) {
                clearAccess(regionId, worldId);
                Map<String, String> placeholders = realtyApi.getRegionPlaceholders(regionId, worldId);
                return Map.entry(result, placeholders);
            }
            return Map.<RealtyBackend.SetTenantResult, Map<String, String>>entry(result, Map.of());
        }, executorState.dbExec()).thenApplyAsync(entry -> switch (entry.getKey()) {
            case RealtyBackend.SetTenantResult.Success success -> {
                ProtectedRegion protectedRegion = current.region();
                protectedRegion.getOwners().clear();
                protectedRegion.getMembers().clear();
                RegionState state;
                if (tenantId != null) {
                    protectedRegion.getOwners().addPlayer(tenantId);
                    state = RegionState.LEASED;
                } else {
                    state = RegionState.FOR_LEASE;
                }
                regionProfileService.applyFlags(current, state, entry.getValue());
                signTextApplicator.updateLoadedSigns(current.world(), regionId,
                        state, entry.getValue());
                yield (SetTenantResult) new SetTenantResult.Success(
                        playerParty(success.previousTenant()), success.landlord(), regionId);
            }
            case RealtyBackend.SetTenantResult.NoLeaseholdContract ignored ->
                    (SetTenantResult) new SetTenantResult.NoLeaseholdContract(regionId);
            case RealtyBackend.SetTenantResult.NotAuthorized ignored ->
                    (SetTenantResult) new SetTenantResult.NotAuthorized(regionId);
            case RealtyBackend.SetTenantResult.Occupied ignored ->
                    (SetTenantResult) new SetTenantResult.Occupied(regionId);
            case RealtyBackend.SetTenantResult.NoChange ignored ->
                    (SetTenantResult) new SetTenantResult.NoChange(regionId);
            case RealtyBackend.SetTenantResult.UpdateFailed ignored ->
                    (SetTenantResult) new SetTenantResult.UpdateFailed(regionId);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return new SetTenantResult.Error(String.valueOf(cause.getMessage()));
        }));
    }

    @Override
    public @NotNull CompletableFuture<SetLandlordResult> setLandlord(
            @NotNull WorldGuardRegion region, @NotNull Party landlord,
            @NotNull ActorContext ctx, boolean vacantOnly) {
        if (holding.isPaidInto(landlord)) {
            return refuseHoldingAccount();
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // Serialized per region: see serializeByRegion for why a write waits its turn.
        return serializeRegion(region, () -> new SetLandlordResult.NoLeaseholdContract(regionId), current -> CompletableFuture.supplyAsync(() -> {
            RealtyBackend.SetLandlordResult result =
                    realtyApi.setLandlord(regionId, worldId, landlord, ctx, vacantOnly);
            boolean written = result instanceof RealtyBackend.SetLandlordResult.Success;
            if (written) {
                clearAccess(regionId, worldId);
            }
            return shown(result, written, regionId, worldId);
        }, executorState.dbExec()).thenApplyAsync(shown -> switch (shown.result()) {
            case RealtyBackend.SetLandlordResult.Success success -> {
                clearVacant(current.region(), shown.stored());
                current.region().getMembers().clear();
                showStoredState(current, shown.stored());
                yield (SetLandlordResult) new SetLandlordResult.Success(
                        success.previousLandlord(), regionId);
            }
            case RealtyBackend.SetLandlordResult.NoLeaseholdContract ignored ->
                    (SetLandlordResult) new SetLandlordResult.NoLeaseholdContract(regionId);
            case RealtyBackend.SetLandlordResult.Occupied ignored ->
                    (SetLandlordResult) new SetLandlordResult.Occupied(regionId);
            case RealtyBackend.SetLandlordResult.NoChange ignored ->
                    (SetLandlordResult) new SetLandlordResult.NoChange(regionId);
            case RealtyBackend.SetLandlordResult.UpdateFailed ignored ->
                    (SetLandlordResult) new SetLandlordResult.UpdateFailed(regionId);
            case RealtyBackend.SetLandlordResult.NotAllowedToReassign refused ->
                    (SetLandlordResult) new SetLandlordResult.NotAllowedToReassign(refused.current());
            case RealtyBackend.SetLandlordResult.NotAllowedToAssign refused ->
                    (SetLandlordResult) new SetLandlordResult.NotAllowedToAssign(refused.requested());
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            return new SetLandlordResult.Error(String.valueOf(cause.getMessage()));
        }));
    }

    @Override
    public @NotNull CompletableFuture<DeleteResult> deleteRegion(
            @NotNull WorldGuardRegion region, boolean includeWorldGuard) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return serializeRegion(region, DeleteResult.NotRegistered::new, current -> (includeWorldGuard
                ? CompletableFuture.<Void>completedFuture(null) : takeOutAccountPeople(current)).thenApplyAsync(ignored -> {
            int deleted = realtyApi.deleteRegion(regionId, worldId);
            if (deleted == 0) {
                return (DeleteResult) new DeleteResult.NotRegistered();
            }
            return (DeleteResult) new DeleteResult.Success();
        }, executorState.dbExec()).thenComposeAsync(result -> {
            if (!(result instanceof DeleteResult.Success)) {
                return CompletableFuture.completedFuture(result);
            }
            // The region's sign rows went with it, by ON DELETE CASCADE.
            signCache.removeRegion(regionId, worldId);
            if (!includeWorldGuard) {
                regionProfileService.clearAllFlags(current);
                return CompletableFuture.completedFuture(result);
            }
            return CompletableFuture.completedFuture(worldGuardRegionRemoval.remove(current)
                    .<DeleteResult>map(DeleteResult.WorldGuardSaveError::new)
                    .orElse(result));
        }, executorState.mainThreadExec())).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new DeleteResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    /**
     * Takes the people an account, firm or group brought out of a region that Realty is about to forget:
     * its access records go with it, and nothing could find those people afterwards. Players added by
     * name stay. Before the delete, so that if it fails the next sync puts them back.
     */
    private @NotNull CompletableFuture<Void> takeOutAccountPeople(@NotNull WorldGuardRegion region) {
        return CompletableFuture.supplyAsync(() -> realtyApi.plotAccess(region.region().getId(),
                region.world().getUID()), executorState.dbExec()).thenAcceptAsync(access -> {
            access.recorded().forEach(region.region().getMembers()::removePlayer);
            if (access.titleHolder() != null && !(access.titleHolder() instanceof Party.Personal)) {
                region.region().getOwners().clear();
            }
        }, executorState.mainThreadExec());
    }

    // --- Delete Subregion ---

    @Override
    public @NotNull CompletableFuture<DeleteSubregionResult> deleteSubregion(@NotNull WorldGuardRegion region,
                                                                             @NotNull ActorContext ctx) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // Read on the calling (main) thread: WorldGuard's region tree is not thread-safe.
        Optional<String> parentId = parentId(region);
        if (parentId.isEmpty()) {
            return done(new DeleteSubregionResult.NotSubregion());
        }
        // Queued, so a redefine cannot put back a region this delete has just removed.
        return serializeRegion(region, DeleteSubregionResult.NotSubregion::new, current -> CompletableFuture.supplyAsync(
                () -> isFreehold(parentId.get(), worldId)
                        ? Optional.of(realtyApi.deleteVacantLeasehold(regionId, worldId, ctx))
                        : Optional.<RealtyBackend.DeleteLeaseholdResult>empty(),
                executorState.dbExec()
        ).thenComposeAsync(deleted -> deleted.isEmpty()
                ? done(new DeleteSubregionResult.NotSubregion())
                : afterVacantDelete(current, regionId, worldId, ctx, deleted.get()),
                executorState.mainThreadExec()
        )).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new DeleteSubregionResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    /** Main thread: a vacant subregion is gone; a rented one is terminated if need be, then marked. */
    private @NotNull CompletableFuture<DeleteSubregionResult> afterVacantDelete(
            @NotNull WorldGuardRegion region, @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull RealtyBackend.DeleteLeaseholdResult deleted) {
        return switch (deleted) {
            case RealtyBackend.DeleteLeaseholdResult.Success ignored -> {
                signCache.removeRegion(regionId, worldId);
                yield done(worldGuardRegionRemoval.remove(region)
                        .<DeleteSubregionResult>map(DeleteSubregionResult.WorldGuardSaveError::new)
                        .orElseGet(DeleteSubregionResult.Deleted::new));
            }
            case RealtyBackend.DeleteLeaseholdResult.NoLeaseholdContract ignored ->
                    done(new DeleteSubregionResult.NotSubregion());
            case RealtyBackend.DeleteLeaseholdResult.NotAuthorized ignored ->
                    done(new DeleteSubregionResult.NotAuthorized());
            case RealtyBackend.DeleteLeaseholdResult.Occupied occupied when occupied.terminationEffectiveDate() != null ->
                    markSubregionForDeletion(regionId, worldId, ctx, occupied.tenantId(), Optional.empty());
            // Rented and not terminating: the landlord's termination, with notice, ends the lease first.
            // This delete holds the region's queue, so it terminates from inside it.
            case RealtyBackend.DeleteLeaseholdResult.Occupied occupied -> terminateHoldingQueue(regionId, worldId, ctx, false)
                    .thenCompose(terminated -> terminated instanceof TerminateResult.Success success
                            ? markSubregionForDeletion(regionId, worldId, ctx, occupied.tenantId(), Optional.of(success))
                            : done(new DeleteSubregionResult.TerminationFailed(terminated)));
        };
    }

    private static <T> @NotNull CompletableFuture<T> done(@NotNull T result) {
        return CompletableFuture.completedFuture(result);
    }

    /** The id of the region's WorldGuard parent. Main thread. */
    private static @NotNull Optional<String> parentId(@NotNull WorldGuardRegion region) {
        return Optional.ofNullable(region.region().getParent()).map(ProtectedRegion::getId);
    }

    /** Whether {@code parentId} is a registered freehold, which makes its child a subregion. Reads the database. */
    private boolean isFreehold(@NotNull String parentId, @NotNull UUID worldId) {
        return realtyApi.getFreeholdContract(parentId, worldId) != null;
    }

    private @NotNull CompletableFuture<DeleteSubregionResult> markSubregionForDeletion(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx,
            @NotNull UUID tenantId, @NotNull Optional<TerminateResult.Success> termination) {
        return CompletableFuture.supplyAsync(() -> switch (realtyApi.markForDeletion(regionId, worldId, ctx)) {
            case RealtyBackend.MarkDeletionResult.Success success -> termination
                    .<DeleteSubregionResult>map(started -> new DeleteSubregionResult.ScheduledWithTermination(
                            success.effectiveDate(), tenantId, started))
                    .orElseGet(() -> new DeleteSubregionResult.Scheduled(success.effectiveDate(), tenantId));
            // The tenant has been told of the termination, so it is not undone.
            case RealtyBackend.MarkDeletionResult refused when termination.isPresent() ->
                    new DeleteSubregionResult.TerminatedNotMarked(termination.get());
            case RealtyBackend.MarkDeletionResult.AlreadyMarked marked ->
                    new DeleteSubregionResult.AlreadyScheduled(marked.effectiveDate());
            case RealtyBackend.MarkDeletionResult.NotAuthorized ignored -> new DeleteSubregionResult.NotAuthorized();
            case RealtyBackend.MarkDeletionResult.NoLeaseholdContract ignored -> new DeleteSubregionResult.NotSubregion();
            // The termination was cancelled or took effect since the delete looked, or the write lost a race.
            case RealtyBackend.MarkDeletionResult.NotTerminating _, RealtyBackend.MarkDeletionResult.UpdateFailed _ ->
                    new DeleteSubregionResult.UpdateFailed(regionId);
        }, executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<CancelSubregionDeleteResult> cancelSubregionDelete(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        Optional<String> parentId = parentId(region);
        if (parentId.isEmpty()) {
            return CompletableFuture.completedFuture(new CancelSubregionDeleteResult.NotSubregion());
        }
        return CompletableFuture.supplyAsync(() -> {
            if (!isFreehold(parentId.get(), worldId)) {
                return new CancelSubregionDeleteResult.NotSubregion();
            }
            return switch (realtyApi.unmarkForDeletion(regionId, worldId, ctx)) {
                case RealtyBackend.UnmarkDeletionResult.Success ignored -> new CancelSubregionDeleteResult.Success();
                case RealtyBackend.UnmarkDeletionResult.NotMarked ignored -> new CancelSubregionDeleteResult.NotScheduled();
                case RealtyBackend.UnmarkDeletionResult.NotAuthorized ignored ->
                        new CancelSubregionDeleteResult.NotAuthorized();
                case RealtyBackend.UnmarkDeletionResult.NoLeaseholdContract ignored ->
                        new CancelSubregionDeleteResult.NotSubregion();
                case RealtyBackend.UnmarkDeletionResult.UpdateFailed ignored ->
                        new CancelSubregionDeleteResult.UpdateFailed(regionId);
            };
        }, executorState.dbExec());
    }

    // --- Rename ---

    @Override
    public @NotNull CompletableFuture<RenameRegionResult> renameRegion(@NotNull WorldGuardRegion region,
                                                                       @NotNull String newName,
                                                                       @NotNull ActorContext ctx) {
        String oldId = region.region().getId();
        UUID worldId = region.world().getUID();
        if (!WorldGuardRegion.isValidName(newName)) {
            return done(new RenameRegionResult.InvalidName());
        }
        // WorldGuard lower-cases region ids.
        String newId = newName.toLowerCase(Locale.ROOT);
        if (newId.equals(oldId)) {
            return done(new RenameRegionResult.SameName());
        }
        // Read on the calling (main) thread: WorldGuard's region tree is not thread-safe.
        if (!WorldGuardRegionRename.isSupported(region.region())) {
            return done(new RenameRegionResult.UnsupportedRegion());
        }
        if (!worldGuardRegionRename.isFree(region, newId)) {
            return done(new RenameRegionResult.NameTaken());
        }
        // A running capture saves under the name it started with.
        if (captureRegistry.isInFlight(oldId, worldId)) {
            return done(new RenameRegionResult.CaptureRunning());
        }
        Optional<String> parentId = parentId(region);
        if (!ctx.bypass() && parentId.isEmpty()) {
            return done(new RenameRegionResult.NotAuthorized());
        }
        // Listeners only hear of a rename that can go ahead, and under the name the region will get.
        if (!events.fireSync(new RegionRenameEvent(region, ctx.player(), newId))) {
            return done(new RenameRegionResult.Cancelled());
        }
        // Both names are held, always in the same order, so two crossing renames cannot wait on each other.
        String first = oldId.compareTo(newId) < 0 ? oldId : newId;
        String second = first.equals(oldId) ? newId : oldId;
        // Once both are held, the region as WorldGuard has it: one queued behind a redefine holds
        // the object the redefine replaced.
        return serializeByRegion(first, worldId, () -> serializeByRegion(second, worldId,
                () -> reread(region, RenameRegionResult.NotRegistered::new,
                        current -> renameHoldingBothNames(current, newId, ctx, parentId)))
        ).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            logger.log(Level.SEVERE, "Could not rename region " + oldId + " to " + newId, cause);
            return new RenameRegionResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    private @NotNull CompletableFuture<RenameRegionResult> renameHoldingBothNames(
            @NotNull WorldGuardRegion region, @NotNull String newId, @NotNull ActorContext ctx,
            @NotNull Optional<String> parentId) {
        String oldId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> {
            // Without the bypass only a subregion may be renamed. The backend checks, in the rename
            // itself, that the parent WorldGuard names is a registered freehold.
            RealtyBackend.RenameRegionResult result = ctx.bypass()
                    ? realtyApi.renameRegion(oldId, newId, worldId, ctx)
                    : realtyApi.renameSubregion(oldId, newId, worldId, parentId.orElseThrow(), ctx);
            return shown(result, result instanceof RealtyBackend.RenameRegionResult.Success, newId, worldId);
        }, executorState.dbExec()).thenComposeAsync(database -> switch (database.result()) {
            case RealtyBackend.RenameRegionResult.Success success -> renameInWorldGuard(
                    region, newId, ctx.player(), success.tenantId(), database.stored());
            case RealtyBackend.RenameRegionResult.NoRegion ignored ->
                    done(new RenameRegionResult.NotRegistered());
            case RealtyBackend.RenameRegionResult.NameTaken ignored ->
                    done(new RenameRegionResult.NameTaken());
            case RealtyBackend.RenameRegionResult.NotAuthorized ignored ->
                    done(new RenameRegionResult.NotAuthorized());
        }, executorState.mainThreadExec());
    }

    /** Main thread: the region has its new name everywhere durable; the in-memory state and listeners follow. */
    private @NotNull RenameRegionResult.Renamed afterWorldGuardRename(
            @NotNull WorldGuardRegion renamed, @NotNull String oldId, @Nullable UUID actorId,
            @NotNull Optional<UUID> tenantId, @Nullable RealtyBackend.RegionWithState state) {
        String newId = renamed.region().getId();
        UUID worldId = renamed.world().getUID();
        signCache.renameRegion(oldId, newId, worldId);
        captureCooldown.rename(oldId, newId, worldId);
        // Flags and signs can show the name. Applying the profile under the new name resets
        // flags set by hand, as every state change does, and drops a grouped profile that
        // listed the old name; the reply warns about the latter.
        showStoredState(renamed, state);
        events.fireSync(new RegionRenamedEvent(renamed, actorId, oldId));
        return new RenameRegionResult.Renamed(renamed, oldId, tenantId,
                regionProfileService.hasGroupedProfile(oldId));
    }

    /** Main thread: the database has the new name; WorldGuard and the in-memory state follow. */
    private @NotNull CompletableFuture<RenameRegionResult> renameInWorldGuard(
            @NotNull WorldGuardRegion region, @NotNull String newId, @Nullable UUID actorId,
            @NotNull Optional<UUID> tenantId, @Nullable RealtyBackend.RegionWithState state) {
        String oldId = region.region().getId();
        UUID worldId = region.world().getUID();
        return switch (worldGuardRegionRename.rename(region, newId)) {
            // Someone made a WorldGuard region with the new name while the database was written.
            case WorldGuardRegionRename.Outcome.NameTaken ignored -> CompletableFuture.supplyAsync(() -> {
                RealtyBackend.RenameRegionResult reversed =
                        realtyApi.renameRegion(newId, oldId, worldId, ActorContext.console());
                if (reversed instanceof RealtyBackend.RenameRegionResult.Success) {
                    return new RenameRegionResult.NameTaken();
                }
                logger.severe("Region " + oldId + " was renamed to " + newId + " in the database, but WorldGuard"
                        + " already has a region named " + newId + " and the database rename could not be"
                        + " reversed (" + reversed + "). Realty knows the region as " + newId
                        + "; WorldGuard still has it as " + oldId + ".");
                return new RenameRegionResult.Error("the region is renamed in the database but not in WorldGuard");
            }, executorState.dbExec());
            case WorldGuardRegionRename.Outcome.Renamed swapped ->
                    done(afterWorldGuardRename(swapped.region(), oldId, actorId, tenantId, state));
            case WorldGuardRegionRename.Outcome.RenamedSaveFailed swapped ->
                    done(new RenameRegionResult.WorldGuardSaveError(
                            afterWorldGuardRename(swapped.region(), oldId, actorId, tenantId, state),
                            swapped.error()));
        };
    }

    @Override
    public @NotNull CompletableFuture<CreateFreeholdResult> createFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable Party titleHolder) {
        if (holding.isPaidInto(authority) || titleHolder != null && holding.isPaidInto(titleHolder)) {
            return refuseHoldingAccount();
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return serializeRegion(region, () -> new CreateFreeholdResult.Error(goneFromWorldGuard(regionId)), current -> CompletableFuture.supplyAsync(() -> {
            boolean created = realtyApi.createFreehold(regionId, worldId, price, authority, titleHolder);
            return created ? titleWritten(true, regionId, worldId, titleHolder) : nothingWritten(false);
        }, executorState.dbExec()).thenApplyAsync(written -> {
            if (written.result()) {
                // The owners of a player's or nobody's region stay as whoever made it left them.
                if (titleHolder != null && !(titleHolder instanceof Party.Personal)) {
                    giveOwners(current.region(), titleHolder, written.owners());
                }
                Party.playerUuidOf(authority).ifPresent(authorityPlayerId ->
                        current.region().getMembers().addPlayer(authorityPlayerId));
                regionProfileService.applyFlags(current,
                        titleHolder != null ? RegionState.SOLD : RegionState.FOR_SALE,
                        written.placeholders());
                return (CreateFreeholdResult) new CreateFreeholdResult.Success(regionId);
            }
            return (CreateFreeholdResult) new CreateFreeholdResult.AlreadyRegistered(regionId);
        }, executorState.mainThreadExec())).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new CreateFreeholdResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    @Override
    public @NotNull CompletableFuture<CreateFreeholdResult> registerFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable Party titleHolder) {
        return createFreehold(region, price, authority, titleHolder);
    }

    @Override
    public @NotNull CompletableFuture<CreateLeaseholdResult> createLeasehold(
            @NotNull WorldGuardRegion region,
            double price, long durationSeconds,
            int maxRenewals, @NotNull Party landlord) {
        if (holding.isPaidInto(landlord)) {
            return refuseHoldingAccount();
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return serializeRegion(region, () -> new CreateLeaseholdResult.Error(goneFromWorldGuard(regionId)), current -> CompletableFuture.supplyAsync(() -> {
            boolean created = realtyApi.createLeasehold(regionId, worldId,
                    price, durationSeconds, maxRenewals, landlord);
            Map<String, String> placeholders = created
                    ? realtyApi.getRegionPlaceholders(regionId, worldId)
                    : Map.<String, String>of();
            return Map.entry(created, placeholders);
        }, executorState.dbExec()).thenApplyAsync(entry -> {
            if (entry.getKey()) {
                regionProfileService.applyFlags(current, RegionState.FOR_LEASE, entry.getValue());
                return (CreateLeaseholdResult) new CreateLeaseholdResult.Success(regionId);
            }
            return (CreateLeaseholdResult) new CreateLeaseholdResult.AlreadyRegistered(regionId);
        }, executorState.mainThreadExec())).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new CreateLeaseholdResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    @Override
    public @NotNull CompletableFuture<CreateLeaseholdResult> registerLeasehold(
            @NotNull WorldGuardRegion region,
            double price, long durationSeconds,
            int maxRenewals, @NotNull Party landlord) {
        return createLeasehold(region, price, durationSeconds, maxRenewals, landlord);
    }

    @Override
    public @NotNull CompletableFuture<QuickCreateSubregionResult> quickCreateSubregion(
            @NotNull WorldGuardRegion parentRegion,
            @NotNull String childName,
            @NotNull Region selection,
            double price, long durationSeconds, int maxRenewals,
            @NotNull Party landlord,
            @NotNull Predicate<@Nullable Party> titleHolderCheck) {
        if (holding.isPaidInto(landlord)) {
            return refuseHoldingAccount();
        }
        String parentId = parentRegion.region().getId();
        UUID worldId = parentRegion.world().getUID();
        // In the parent's queue, so a redefine of the parent and this create are ordered, and the
        // child gets the parent WorldGuard has.
        return serializeRegion(parentRegion, () -> new QuickCreateSubregionResult.NoFreeholdContract(parentId), parent -> CompletableFuture.<Map.Entry<QuickCreateSubregionResult, Map<String, String>>>supplyAsync(() -> {
            FreeholdContractEntity freehold = realtyApi.getFreeholdContract(parentId, worldId);
            if (freehold == null) {
                return Map.entry(new QuickCreateSubregionResult.NoFreeholdContract(parentId), Map.of());
            }
            if (!titleHolderCheck.test(freehold.titleHolderParty())) {
                return Map.entry(new QuickCreateSubregionResult.ParentTitleChanged(parentId), Map.of());
            }
            boolean created = realtyApi.createLeasehold(
                    childName, worldId, price, durationSeconds, maxRenewals, landlord);
            if (!created) {
                return Map.entry(new QuickCreateSubregionResult.RegionExists(childName), Map.of());
            }
            Map<String, String> placeholders = realtyApi.getRegionPlaceholders(childName, worldId);
            return Map.entry(new QuickCreateSubregionResult.Success(childName, parentId), placeholders);
        }, executorState.dbExec()).thenComposeAsync(entry -> {
            QuickCreateSubregionResult result = entry.getKey();
            if (result instanceof QuickCreateSubregionResult.Success) {
                Map<String, String> placeholders = entry.getValue();
                ProtectedRegion childRegion = createProtectedRegion(childName, selection);
                try {
                    childRegion.setParent(parent.region());
                } catch (ProtectedRegion.CircularInheritanceException ex) {
                    return CompletableFuture.completedFuture(
                            (QuickCreateSubregionResult) new QuickCreateSubregionResult.Error(
                                    "Circular region inheritance"));
                }
                RegionManager regionManager = regionManager(parent.world());
                if (regionManager != null) {
                    regionManager.addRegion(childRegion);
                }
                Party.playerUuidOf(landlord).ifPresent(childRegion.getOwners()::addPlayer);
                WorldGuardRegion childWgRegion = new WorldGuardRegion(childRegion, parent.world());
                regionProfileService.applyFlags(childWgRegion, RegionState.FOR_LEASE, placeholders);
            }
            return CompletableFuture.completedFuture(result);
        }, executorState.mainThreadExec())).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new QuickCreateSubregionResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    // --- Scheduler steps on one region ---

    /**
     * Removes the WorldGuard region of a subregion the scheduler's sweep deleted from the
     * database, and tells its landlord. It waits its turn on the region: a redefine that passed its
     * checks before the sweep would otherwise put the region back after it was removed. Not part
     * of {@link RealtyPaperApi}; the scheduler calls it.
     */
    public @NotNull CompletableFuture<Void> removeSweptSubregion(@NotNull RealtyBackend.DeletedLeasehold deleted) {
        String regionId = deleted.worldGuardRegionId();
        UUID worldId = deleted.worldId();
        return logFailure(this.<Void>serializeByRegion(regionId, worldId, () -> onMainThread(() -> {
            // Whether or not WorldGuard still has the region, its sign rows are gone.
            signCache.removeRegion(regionId, worldId);
            ifInWorldGuard(regionId, worldId, "Subregion " + regionId + " was deleted", region -> {
                worldGuardRegionRemoval.remove(region).ifPresent(saveError -> logger.warning("Subregion "
                        + regionId + " was deleted, but WorldGuard could not save its removal: " + saveError));
                events.fireSync(new ScheduledSubregionDeletedEvent(region, deleted.landlord()));
            });
            return null;
        })), () -> "remove swept subregion " + regionId);
    }

    /**
     * Releases the WorldGuard region of a lease the scheduler expired in the database, in its turn
     * on the region. Not part of {@link RealtyPaperApi}; the scheduler calls it.
     */
    public @NotNull CompletableFuture<Void> releaseExpiredLease(@NotNull RealtyBackend.ExpiredLeasehold expired) {
        return releaseEndedLease(expired.worldGuardRegionId(), new EndedLease(expired.worldId(),
                expired.realtyRegionId(), expired.tenantId(), null,
                region -> new LeaseExpiredEvent(region, expired.tenantId(), expired.landlord())));
    }

    /**
     * Releases the WorldGuard region of a lease the scheduler terminated in the database, in its
     * turn on the region, and pays the tenant's refund before the event that reports it. Not part
     * of {@link RealtyPaperApi}; the scheduler calls it.
     */
    public @NotNull CompletableFuture<Void> releaseTerminatedLease(@NotNull RealtyBackend.TerminatedLeasehold terminated) {
        return releaseEndedLease(terminated.worldGuardRegionId(), new EndedLease(terminated.worldId(),
                terminated.realtyRegionId(), terminated.tenantId(), terminated,
                region -> new LeaseTerminatedEvent(region, terminated.tenantId(), terminated.landlord(),
                        terminated.refund(), terminated.terminatedByRole())));
    }

    /**
     * An ended lease as its release needs it, apart from the region's name, which can change
     * while it waits.
     *
     * @param termination the lease when the scheduler terminated it, whose refund the release
     *                    pays; null for an expired lease
     * @param endedEvent  the event the release fires once the region is released
     * @param settled     set once the release has come to its settle step, so a failure before it
     *                    can report the refund unpaid
     */
    private record EndedLease(@NotNull UUID worldId, int realtyRegionId, @NotNull UUID tenantId,
                              @Nullable RealtyBackend.TerminatedLeasehold termination,
                              @NotNull Function<WorldGuardRegion, RealtyRegionEvent> endedEvent,
                              @NotNull AtomicBoolean settled) {

        EndedLease(@NotNull UUID worldId, int realtyRegionId, @NotNull UUID tenantId,
                   @Nullable RealtyBackend.TerminatedLeasehold termination,
                   @NotNull Function<WorldGuardRegion, RealtyRegionEvent> endedEvent) {
            this(worldId, realtyRegionId, tenantId, termination, endedEvent, new AtomicBoolean());
        }

        /** What a release that failed before its settle step left undone, for the admin who reads its log. */
        @NotNull String unsettled() {
            return termination == null || termination.refund() <= 0 || settled.get() ? ""
                    : ". " + unpaidRefund(termination);
        }
    }

    /**
     * Settles an ended lease with the region's current name: pays a termination's refund. Runs
     * whether or not WorldGuard still has the region. Main thread.
     */
    private void settle(@NotNull EndedLease lease, @NotNull String regionName) {
        lease.settled().set(true);
        if (lease.termination() != null) {
            refundTermination(lease.termination(), regionName);
        }
    }

    /**
     * Releases the region of an ended lease in its turn on the region, so a rename or redefine
     * already running on it finishes first. In its turn it reads the region's current name by its
     * stable id: a rename that committed after the scheduler read the lease, while it waited, moves
     * the release to the new name; otherwise {@link #releaseInTurn} releases it. A deleted region,
     * or a read that failed, only settles: the region now under the old name may be another one.
     */
    private @NotNull CompletableFuture<Void> releaseEndedLease(@NotNull String regionId, @NotNull EndedLease lease) {
        return logFailure(this.<Void>serializeByRegion(regionId, lease.worldId(), () -> CompletableFuture
                .supplyAsync(() -> realtyApi.getWorldGuardRegionId(lease.realtyRegionId()), executorState.dbExec())
                .handle((current, ex) -> {
                    if (ex != null) {
                        logger.log(Level.WARNING, "Could not read the current name of region " + regionId
                                + " (Realty id " + lease.realtyRegionId() + "), so its ended lease is only"
                                + " settled. Tenant " + lease.tenantId() + " may still be a WorldGuard owner of"
                                + " the region and must be removed by hand.", ex);
                    }
                    // A failed read gives no name, so it is handled like a deleted region.
                    return current;
                })
                .thenCompose(current -> {
                    if (current == null) {
                        return onMainThread(() -> {
                            settle(lease, regionId);
                            return null;
                        });
                    }
                    if (!current.equals(regionId)) {
                        // Not waited for: a rename takes both names' queues, so holding this one while
                        // waiting on the new name's could deadlock against a rename back.
                        releaseEndedLease(current, lease);
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                    return releaseInTurn(regionId, lease);
                })), () -> "release the region of ended lease " + regionId + lease.unsettled());
    }

    /**
     * The release of an ended lease once its turn on {@code regionId} has come and the name has
     * held: on the main thread it runs the lease's settle step, whether or not WorldGuard still has
     * the region; then the tenant stops owning it, its members are removed, its flags and signs are
     * redrawn from the stored state, and the lease's event is fired.
     */
    private @NotNull CompletableFuture<Void> releaseInTurn(@NotNull String regionId, @NotNull EndedLease lease) {
        UUID worldId = lease.worldId();
        // A failed read only skips the redraw; the lease is still released, settled and reported.
        return CompletableFuture.supplyAsync(() -> {
                    clearAccess(regionId, worldId);
                    return readStoredState(regionId, worldId);
                }, executorState.dbExec())
                .thenApplyAsync(stored -> {
                    settle(lease, regionId);
                    ifInWorldGuard(regionId, worldId, "The lease of " + regionId + " ended", region -> {
                        region.region().getOwners().removePlayer(lease.tenantId());
                        clearVacant(region.region(), stored);
                        // Members leave with the tenant, or a tenant who added themselves keeps access rent-free.
                        region.region().getMembers().clear();
                        showStoredState(region, stored);
                        events.fireSync(lease.endedEvent().apply(region));
                    });
                    return null;
                }, executorState.mainThreadExec());
    }

    /**
     * Pays a terminated lease's refund, landlord to tenant, and logs a failed one for an admin.
     * {@code regionName} is the region's current name, for the memo and the log. Main thread.
     */
    private void refundTermination(@NotNull RealtyBackend.TerminatedLeasehold terminated,
                                   @NotNull String regionName) {
        if (terminated.refund() <= 0) {
            return;
        }
        String error;
        try {
            // No player caused this payment, so it has no initiator.
            PaymentResult refund = economyProvider.transfer(terminated.landlord(),
                    Party.personal(terminated.tenantId()), terminated.refund(),
                    "Lease Termination Refund: " + regionName, null);
            if (!(refund instanceof PaymentResult.Failure failure)) {
                return;
            }
            error = failure.errorMessage();
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "The lease termination refund for region " + regionName + " threw", ex);
            error = ex.getMessage() != null ? ex.getMessage() : ex.toString();
        }
        logger.warning("Lease termination refund for region " + regionName + " failed: " + error + ". "
                + unpaidRefund(terminated) + ".");
    }

    /**
     * Everything an admin needs to repay a terminated lease's tenant by hand. The landlord is shown
     * by its ids, not its name, which would need a Treasury read on the main thread.
     */
    private static @NotNull String unpaidRefund(@NotNull RealtyBackend.TerminatedLeasehold terminated) {
        return "Tenant " + terminated.tenantId() + " was not paid " + CurrencyFormatter.format(terminated.refund())
                + " by landlord " + terminated.landlord();
    }

    /**
     * Runs {@code body} with the region when WorldGuard has it; else logs that {@code happened}
     * without a change in WorldGuard, as a rename meanwhile or a missing world leaves it. Main thread.
     */
    private void ifInWorldGuard(@NotNull String regionId, @NotNull UUID worldId, @NotNull String happened,
                                @NotNull Consumer<WorldGuardRegion> body) {
        WorldGuardRegion region = WorldGuardRegionResolver.resolve(server, worldId, regionId);
        if (region == null) {
            logger.warning(happened + ", but its world " + worldId + " or its WorldGuard region could not be"
                    + " found, so nothing was changed in WorldGuard.");
            return;
        }
        body.accept(region);
    }

    /** Logs a failure of a scheduler step: the scheduler does not wait for it, so here or not at all. */
    private <T> @NotNull CompletableFuture<T> logFailure(@NotNull CompletableFuture<T> step,
                                                         @NotNull Supplier<String> what) {
        return step.exceptionally(ex -> {
            logger.log(Level.SEVERE, "Could not " + what.get(), ex);
            return null;
        });
    }

    // --- Redefine ---

    /**
     * What the database says about a redefine: a refusal, or whether the region is a subregion
     * and whom to notify.
     */
    private record RedefineCheck(@NotNull Optional<RedefineRegionResult> refusal, boolean subregion,
                                 @NotNull Optional<UUID> occupantId) {

        static @NotNull RedefineCheck refused(@NotNull RedefineRegionResult refusal) {
            return new RedefineCheck(Optional.of(refusal), false, Optional.empty());
        }
    }

    @Override
    public @NotNull CompletableFuture<RedefineRegionResult> redefineRegion(@NotNull WorldGuardRegion region,
                                                                           @NotNull Region selection,
                                                                           @NotNull ActorContext ctx) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // Read on the calling (main) thread: WorldGuard's region tree is not thread-safe.
        if (!WorldGuardRegionRename.isSupported(region.region())) {
            return done(new RedefineRegionResult.UnsupportedRegion());
        }
        Optional<ProtectedRegion> built = SubregionSelectionValidator.toProtectedRegion(regionId, selection);
        if (built.isEmpty()) {
            return done(new RedefineRegionResult.UnsupportedSelection());
        }
        ProtectedRegion replacement = built.get();
        if (selection.getWorld() != null && !selection.getWorld().getName().equals(region.world().getName())) {
            return done(new RedefineRegionResult.WrongWorld());
        }
        if (WorldGuardRegionRedefine.sameShape(region.region(), replacement)) {
            return done(new RedefineRegionResult.SameShape());
        }
        if (captureRegistry.isInFlight(regionId, worldId)) {
            return done(new RedefineRegionResult.CaptureRunning());
        }
        // Serialised with rent and buy, so the region cannot be let between the check and the swap.
        // The checks above are fast paths on the caller's region; in its turn the redefine checks
        // the shape again on the region as WorldGuard has it, which a redefine ahead may have changed.
        return serializeRegion(region, RedefineRegionResult.NotRegistered::new, current -> {
            if (WorldGuardRegionRedefine.sameShape(current.region(), replacement)) {
                return done(new RedefineRegionResult.SameShape());
            }
            Optional<String> parentId = parentId(current);
            return CompletableFuture
                    .supplyAsync(() -> checkRedefine(regionId, worldId, parentId, ctx), executorState.dbExec())
                    .thenComposeAsync(check -> check.refusal().map(RealtyPaperApiImpl::done)
                                    .orElseGet(() -> redefineInWorldGuard(current, selection, replacement, check, ctx)),
                            executorState.mainThreadExec());
        }).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            logger.log(Level.SEVERE, "Could not redefine region " + regionId, cause);
            return new RedefineRegionResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    /** Database thread: whether the actor may redefine the region, and whom to tell. */
    private @NotNull RedefineCheck checkRedefine(@NotNull String regionId, @NotNull UUID worldId,
                                                 @NotNull Optional<String> parentId, @NotNull ActorContext ctx) {
        LeaseholdContractEntity lease = realtyApi.getLeaseholdContract(regionId, worldId);
        FreeholdContractEntity freehold = realtyApi.getFreeholdContract(regionId, worldId);
        if (lease == null && freehold == null) {
            return RedefineCheck.refused(new RedefineRegionResult.NotRegistered());
        }
        boolean subregion = lease != null && parentId.isPresent() && isFreehold(parentId.get(), worldId);
        if (!ctx.bypass()) {
            if (!subregion || !ctx.mayManage(lease.landlord())) {
                return RedefineCheck.refused(new RedefineRegionResult.NotAuthorized());
            }
            if (lease.tenantId() != null) {
                return RedefineCheck.refused(new RedefineRegionResult.Occupied());
            }
        }
        Optional<UUID> occupantId = lease != null && lease.tenantId() != null
                ? Optional.of(lease.tenantId())
                : Optional.ofNullable(freehold == null ? null : freehold.titleHolderId());
        return new RedefineCheck(Optional.empty(), subregion, occupantId);
    }

    /** Main thread: checks the shape against its surroundings, then swaps it in and removes the capture. */
    private @NotNull CompletableFuture<RedefineRegionResult> redefineInWorldGuard(
            @NotNull WorldGuardRegion region, @NotNull Region selection, @NotNull ProtectedRegion replacement,
            @NotNull RedefineCheck check, @NotNull ActorContext ctx) {
        Optional<RedefineRegionResult> refusal = worldGuardRegionRedefine.check(
                region, selection, replacement, check.subregion(), subregionMinVolume.getAsInt());
        if (refusal.isPresent()) {
            return done(refusal.get());
        }
        // Checked again here: a capture can begin while the database is read, and it would save the
        // old shape after the swap. The check, the event and the swap share this main-thread task,
        // so none can begin between them.
        if (captureRegistry.isInFlight(region.region().getId(), region.world().getUID())) {
            return done(new RedefineRegionResult.CaptureRunning());
        }
        if (!events.fireSync(new RegionRedefineEvent(region, ctx.player(), replacement))) {
            return done(new RedefineRegionResult.Cancelled());
        }
        ProtectedRegion old = region.region();
        long oldVolume = SubregionSelectionValidator.blockVolume(old);
        long newVolume = SubregionSelectionValidator.blockVolume(selection);
        WorldGuardRegionRedefine.Outcome outcome = worldGuardRegionRedefine.redefine(region, replacement);
        WorldGuardRegion redefined = outcome.region();
        String regionId = old.getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> deleteCapture(regionId, worldId), executorState.dbExec())
                .thenApplyAsync(captureRemoved -> {
                    events.fireSync(new RegionRedefinedEvent(redefined, ctx.player(), old));
                    RedefineRegionResult.Redefined result = new RedefineRegionResult.Redefined(
                            redefined, oldVolume, newVolume, check.occupantId(), captureRemoved);
                    return outcome.saveError()
                            .<RedefineRegionResult>map(error -> new RedefineRegionResult.WorldGuardSaveError(result, error))
                            .orElse(result);
                }, executorState.mainThreadExec());
    }

    /**
     * Database thread: deletes the region's captured schematic, which shows the old shape. A
     * failure is logged and does not undo the redefine.
     */
    private boolean deleteCapture(@NotNull String regionId, @NotNull UUID worldId) {
        try {
            return realtyApi.deleteSchematic(regionId, worldId);
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Could not delete the capture of redefined region " + regionId, ex);
            return false;
        }
    }

    // --- Sign Operations ---

    @Override
    public @NotNull CompletableFuture<PlaceSignResult> placeSign(
            @NotNull WorldGuardRegion region,
            @NotNull UUID signWorldId, int blockX, int blockY, int blockZ) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> {
            try (SqlSessionWrapper session = database.openSession(true)) {
                RealtySignEntity existing = session.realtySignMapper()
                        .selectByPosition(signWorldId, blockX, blockY, blockZ);
                if (existing == null) {
                    int rows = session.realtySignMapper()
                            .insert(signWorldId, blockX, blockY, blockZ, regionId, worldId);
                    if (rows == 0) {
                        return (PlaceSignResult) new PlaceSignResult.NotRegistered(regionId);
                    }
                    RealtyRegionEntity regionEntity = session.realtyRegionMapper()
                            .selectByWorldGuardRegion(regionId, worldId);
                    if (regionEntity != null) {
                        signCache.put(signWorldId, blockX, blockY, blockZ,
                                regionEntity.realtyRegionId(), regionId, worldId);
                    }
                }
                RealtyBackend.RegionWithState rws = realtyApi.getRegionWithState(regionId, worldId);
                if (rws != null) {
                    executorState.mainThreadExec().execute(() ->
                            signTextApplicator.applySignText(
                                    server.getWorld(signWorldId),
                                    blockX, blockY, blockZ,
                                    regionId, rws.state(), rws.placeholders()));
                }
                return (PlaceSignResult) new PlaceSignResult.Success(regionId);
            }
        }, executorState.dbExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new PlaceSignResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    @Override
    public @NotNull CompletableFuture<RemoveSignResult> removeSign(
            @NotNull UUID signWorldId, int blockX, int blockY, int blockZ) {
        return CompletableFuture.supplyAsync(() -> {
            try (SqlSessionWrapper session = database.openSession(true)) {
                int rows = session.realtySignMapper()
                        .deleteByPosition(signWorldId, blockX, blockY, blockZ);
                if (rows == 0) {
                    return (RemoveSignResult) new RemoveSignResult.NotRegistered();
                }
                signCache.remove(signWorldId, blockX, blockY, blockZ);
                return (RemoveSignResult) new RemoveSignResult.Success();
            }
        }, executorState.dbExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            cause.printStackTrace();
            return new RemoveSignResult.Error(String.valueOf(cause.getMessage()));
        });
    }

    @Override
    public @NotNull CompletableFuture<List<RealtySignEntity>> listSigns(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(() -> {
            try (SqlSessionWrapper session = database.openSession(true)) {
                return session.realtySignMapper().selectByRegion(regionId, worldId);
            }
        }, executorState.dbExec());
    }

    // ═══════════════════════════════════════
    // SIMPLE PROXY OPERATIONS
    // ═══════════════════════════════════════

    @Override
    public @NotNull CompletableFuture<RealtyBackend.InviteAgentResult> inviteAgent(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext inviter, @NotNull ActorContext invitee, boolean bypassConflict) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.inviteAgent(regionId, worldId, inviter, invitee, bypassConflict),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.AcceptAgentInviteResult> acceptAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext invitee, boolean bypassConflict) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.acceptAgentInvite(regionId, worldId, invitee, bypassConflict),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.WithdrawAgentInviteResult> withdrawAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull UUID inviteeId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.withdrawAgentInvite(regionId, worldId, inviteeId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RejectAgentInviteResult> rejectAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull UUID inviteeId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.rejectAgentInvite(regionId, worldId, inviteeId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<Integer> removeSanctionedAuctioneer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull UUID auctioneerId, @NotNull UUID actorId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.removeSanctionedAuctioneer(regionId, worldId, auctioneerId, actorId),
                executorState.dbExec());
    }

    /**
     * {@link #thenFire} behind a cancellable pre-event: in the region's turn, fires
     * {@code preEvent} on the main thread, then makes the backend call and fires its post-events if
     * no listener cancelled it, else gives {@code cancelled}. A region WorldGuard no longer knows
     * fires no events and goes ahead, so the backend decides the outcome. {@code result} turns what
     * the call returned into the caller's result.
     */
    private <T, R> @NotNull CompletableFuture<R> gatedFire(@NotNull String regionId, @NotNull UUID worldId,
                                                           @NotNull Function<WorldGuardRegion, RealtyRegionEvent> preEvent,
                                                           @NotNull Supplier<T> call,
                                                           @NotNull BiConsumer<WorldGuardRegion, T> postEvents,
                                                           @NotNull Function<T, R> result,
                                                           @NotNull Supplier<R> cancelled) {
        return serializeByRegion(regionId, worldId, () -> onMainThread(() -> {
            WorldGuardRegion region = WorldGuardRegionResolver.resolve(server, worldId, regionId);
            return region == null || events.fireSync(preEvent.apply(region));
        }).thenCompose(proceed -> proceed
                ? thenFireInTurn(regionId, worldId, call, postEvents).thenApply(result)
                : CompletableFuture.completedFuture(cancelled.get())));
    }

    /**
     * In the region's turn, runs a backend call on the database executor, then hands its result to
     * {@code postEvents} on the main thread with the region, when WorldGuard still knows it. Queued
     * like every other write to the region, so a rename or redefine cannot land between the write
     * and the redraw.
     */
    private <R> @NotNull CompletableFuture<R> thenFire(@NotNull String regionId, @NotNull UUID worldId,
                                                       @NotNull Supplier<R> call,
                                                       @NotNull BiConsumer<WorldGuardRegion, R> postEvents) {
        return serializeByRegion(regionId, worldId, () -> thenFireInTurn(regionId, worldId, call, postEvents));
    }

    /** {@link #thenFire} once the region's turn has come. */
    private <R> @NotNull CompletableFuture<R> thenFireInTurn(@NotNull String regionId, @NotNull UUID worldId,
                                                             @NotNull Supplier<R> call,
                                                             @NotNull BiConsumer<WorldGuardRegion, R> postEvents) {
        return CompletableFuture.supplyAsync(call, executorState.dbExec()).thenApplyAsync(result -> {
            WorldGuardRegion region = WorldGuardRegionResolver.resolve(server, worldId, regionId);
            if (region != null) {
                postEvents.accept(region, result);
            }
            return result;
        }, executorState.mainThreadExec());
    }

    private static @NotNull Instant toInstant(@NotNull LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant();
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.CreateAuctionResult> createAuction(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, long biddingDurationSeconds,
            long paymentDurationSeconds, double minBid, double minBidStep) {
        UUID auctioneerId = ctx.requirePlayer();
        return gatedFire(regionId, worldId,
                region -> new AuctionCreateEvent(region, auctioneerId, minBid, minBidStep,
                        biddingDurationSeconds, paymentDurationSeconds),
                () -> {
                    RealtyBackend.CreateAuctionResult result = realtyApi.createAuction(regionId,
                            worldId, ctx, biddingDurationSeconds, paymentDurationSeconds, minBid,
                            minBidStep);
                    return shown(result, result instanceof RealtyBackend.CreateAuctionResult.Success,
                            regionId, worldId);
                },
                (region, shown) -> {
                    if (shown.result() instanceof RealtyBackend.CreateAuctionResult.Success) {
                        events.fireSync(new AuctionCreatedEvent(region, auctioneerId, minBid,
                                minBidStep, biddingDurationSeconds, paymentDurationSeconds,
                                Instant.now().plusSeconds(biddingDurationSeconds)));
                        showStoredState(region, shown.stored());
                    }
                },
                Shown::result,
                RealtyBackend.CreateAuctionResult.Cancelled::new);
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId, @Nullable UUID actorId) {
        return cancelAuction(regionId, worldId, actorId, () -> realtyApi.cancelAuction(regionId, worldId));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx) {
        return cancelAuction(regionId, worldId, ctx.player(),
                () -> realtyApi.cancelAuction(regionId, worldId, ctx));
    }

    private @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId, @Nullable UUID actorId,
            @NotNull Supplier<RealtyBackend.CancelAuctionResult> cancel) {
        return thenFire(regionId, worldId,
                () -> {
                    RealtyBackend.CancelAuctionResult result = cancel.get();
                    return shown(result, result.deleted() > 0, regionId, worldId);
                },
                (region, shown) -> {
                    if (shown.result().deleted() > 0) {
                        events.fireSync(new AuctionCancelledEvent(region, shown.result().bidders(), actorId));
                    }
                    showStoredState(region, shown.stored());
                }).thenApply(Shown::result);
    }

    /** What the bid's post-event needs beyond the result: when bidding now ends. */
    private record PlacedBid(@NotNull RealtyBackend.BidResult result, @Nullable Instant biddingEndsAt) {}

    @Override
    public @NotNull CompletableFuture<RealtyBackend.BidResult> performBid(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party bidder, double bidAmount, boolean bypassConflict) {
        if (holding.isPaidInto(bidder)) {
            return refuseHoldingAccount();
        }
        UUID placedBy = ctx.requirePlayer();
        return gatedFire(regionId, worldId, region -> new AuctionBidEvent(region, bidder, placedBy, bidAmount),
                () -> {
                    RealtyBackend.BidResult result = realtyApi.performBid(regionId, worldId, ctx, bidder,
                            bidAmount, bypassConflict);
                    if (!(result instanceof RealtyBackend.BidResult.Success)) {
                        return new PlacedBid(result, null);
                    }
                    RealtyBackend.RegionInfo info = realtyApi.getRegionInfo(regionId, worldId);
                    Instant endsAt = info.auction() == null || info.highestBid() == null ? null
                            : toInstant(info.highestBid().bidTime())
                                    .plusSeconds(info.auction().biddingDurationSeconds());
                    return new PlacedBid(result, endsAt);
                },
                (region, placed) -> {
                    if (placed.result() instanceof RealtyBackend.BidResult.Success success
                            && placed.biddingEndsAt() != null) {
                        events.fireSync(new AuctionBidPlacedEvent(region, bidder, placedBy,
                                bidAmount, success.previousBidder(), placed.biddingEndsAt()));
                    }
                },
                PlacedBid::result,
                RealtyBackend.BidResult.Cancelled::new);
    }

    @Override
    public @NotNull CompletableFuture<List<RealtyBackend.ActiveAuction>> listActiveAuctions() {
        return CompletableFuture.supplyAsync(realtyApi::listActiveAuctions, executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<RealtyBackend.OfferListing>> listOfferListings() {
        return CompletableFuture.supplyAsync(realtyApi::listOfferListings, executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.OfferResult> placeOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer, double price, boolean bypassConflict) {
        if (holding.isPaidInto(offerer)) {
            return refuseHoldingAccount();
        }
        UUID placedBy = ctx.requirePlayer();
        return gatedFire(regionId, worldId, region -> new OfferPlaceEvent(region, offerer, placedBy, price),
                () -> realtyApi.placeOffer(regionId, worldId, ctx, offerer, price, bypassConflict),
                (region, result) -> {
                    if (result instanceof RealtyBackend.OfferResult.Success success) {
                        events.fireSync(new OfferPlacedEvent(region, offerer, placedBy,
                                success.titleHolder(), price));
                    }
                },
                Function.identity(),
                RealtyBackend.OfferResult.Cancelled::new);
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.AcceptOfferResult> acceptOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer) {
        UUID accepterId = ctx.requirePlayer();
        return gatedFire(regionId, worldId, region -> new OfferAcceptEvent(region, accepterId, offerer),
                () -> realtyApi.acceptOffer(regionId, worldId, ctx, offerer),
                (region, result) -> {
                    if (result instanceof RealtyBackend.AcceptOfferResult.Success accepted) {
                        events.fireSync(new OfferAcceptedEvent(region, accepterId, offerer,
                                accepted.placedBy(), accepted.price(), accepted.totalDue(),
                                toInstant(accepted.paymentDeadline())));
                    }
                },
                Function.identity(),
                RealtyBackend.AcceptOfferResult.Cancelled::new);
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.WithdrawOfferResult> withdrawOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer) {
        return thenFire(regionId, worldId,
                () -> realtyApi.withdrawOffer(regionId, worldId, ctx, offerer),
                (region, result) -> {
                    if (result instanceof RealtyBackend.WithdrawOfferResult.Success success) {
                        events.fireSync(new OfferWithdrawnEvent(region, offerer,
                                success.titleHolder()));
                    }
                });
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RejectOfferResult> rejectOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer) {
        return thenFire(regionId, worldId,
                () -> realtyApi.rejectOffer(regionId, worldId, ctx, offerer),
                (region, result) -> {
                    if (result instanceof RealtyBackend.RejectOfferResult.Success success) {
                        events.fireSync(new OfferRejectedEvent(region, ctx.player(), success.offerer().party(),
                                success.offerer().placedBy()));
                    }
                });
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RejectAllOffersResult> rejectAllOffers(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx) {
        return thenFire(regionId, worldId,
                () -> realtyApi.rejectAllOffers(regionId, worldId, ctx),
                (region, result) -> {
                    if (result instanceof RealtyBackend.RejectAllOffersResult.Success success) {
                        for (RealtyBackend.Placed offerer : success.offerers()) {
                            events.fireSync(new OfferRejectedEvent(region, ctx.player(), offerer.party(),
                                    offerer.placedBy()));
                        }
                    }
                });
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ToggleOffersResult> toggleOffers(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, boolean accepting) {
        return thenFire(regionId, worldId,
                () -> realtyApi.toggleOffers(regionId, worldId, ctx, accepting),
                (region, result) -> {
                    if (result instanceof RealtyBackend.ToggleOffersResult.Success) {
                        events.fireSync(new OffersToggledEvent(region, accepting, ctx.player()));
                    }
                });
    }

    // --- Sale fees ---

    @Override
    public @NotNull CompletableFuture<FeeQuote> previewFees(@NotNull WorldGuardRegion region,
                                                            @NotNull Party buyer, double price) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(
                () -> realtyApi.previewFees(regionId, worldId, buyer, price), executorState.dbExec());
    }

    /**
     * Who a fee set or removed by {@code ctx} is paid to: the freehold's authority, or the acting
     * player. Empty when there is none to name, such as the console acting for itself; the backend
     * then decides the outcome. Runs on the database executor.
     */
    private @NotNull Optional<Party> feeRecipient(@NotNull String regionId, @NotNull UUID worldId,
                                                  @NotNull ActorContext ctx, boolean asAuthority) {
        if (asAuthority) {
            FreeholdContractEntity contract = realtyApi.getFreeholdContract(regionId, worldId);
            return Optional.ofNullable(contract).map(FreeholdContractEntity::authority);
        }
        return Optional.ofNullable(ctx.player()).map(Party::personal);
    }

    /** A backend result, with the party the fee concerned when it could be named. */
    private record FeeCall<R>(@NotNull R result, @Nullable Party recipient) {}

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetFeeResult> setFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx,
            double percent, @NotNull FeeSide side, boolean asAuthority) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        UUID actorId = ctx.player();
        return CompletableFuture.supplyAsync(
                        () -> feeRecipient(regionId, worldId, ctx, asAuthority), executorState.dbExec())
                .thenComposeAsync(recipient -> {
                    // Always fired, so a veto cannot be bypassed; the recipient is null when unnamed.
                    if (!events.fireSync(
                            new FeeChangeEvent(region, recipient.orElse(null), side, percent, null, actorId))) {
                        return CompletableFuture.completedFuture(
                                (RealtyBackend.SetFeeResult) new RealtyBackend.SetFeeResult.Cancelled());
                    }
                    return CompletableFuture.supplyAsync(
                            () -> realtyApi.setFee(regionId, worldId, ctx, percent, side, asAuthority),
                            executorState.dbExec()
                    ).thenApplyAsync(result -> {
                        if (result instanceof RealtyBackend.SetFeeResult.Success success) {
                            events.fireSync(new FeeChangedEvent(region, success.recipient(), side, percent,
                                    success.previousPercent(), actorId));
                        }
                        return result;
                    }, executorState.mainThreadExec());
                }, executorState.mainThreadExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RemoveFeeResult> removeFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, boolean asAuthority) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> {
            Party recipient = feeRecipient(regionId, worldId, ctx, asAuthority).orElse(null);
            return new FeeCall<>(realtyApi.removeFee(regionId, worldId, ctx, asAuthority), recipient);
        }, executorState.dbExec()).thenApplyAsync(call -> {
            if (call.result() instanceof RealtyBackend.RemoveFeeResult.Success) {
                events.fireSync(new FeeRemovedEvent(region, call.recipient()));
            }
            return call.result();
        }, executorState.mainThreadExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ResolveFeeResult> approveFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull Party recipient) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(
                () -> realtyApi.approveFee(regionId, worldId, ctx, recipient), executorState.dbExec()
        ).thenApplyAsync(result -> {
            if (result instanceof RealtyBackend.ResolveFeeResult.Success success) {
                events.fireSync(new FeeApprovedEvent(region, recipient, success.side(), success.percent(),
                        ctx.player()));
            }
            return result;
        }, executorState.mainThreadExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ResolveFeeResult> rejectFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull Party recipient) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(
                () -> realtyApi.rejectFee(regionId, worldId, ctx, recipient), executorState.dbExec()
        ).thenApplyAsync(result -> {
            if (result instanceof RealtyBackend.ResolveFeeResult.Success success) {
                events.fireSync(new FeeRejectedEvent(region, recipient, success.side(), success.percent(),
                        ctx.player()));
            }
            return result;
        }, executorState.mainThreadExec());
    }

    @Override
    public @NotNull CompletableFuture<List<RealtyBackend.FeeListing>> listFees(@NotNull WorldGuardRegion region) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> realtyApi.listFees(regionId, worldId), executorState.dbExec());
    }

    /**
     * Fires the {@link LevyChangeEvent} on the main thread, makes the change on the database
     * executor unless a listener cancelled it, then fires the {@link LevyChangedEvent} on the main
     * thread once the choice stands.
     */
    private @NotNull CompletableFuture<RealtyBackend.SetLevyResult> changeLevy(
            @Nullable WorldGuardRegion region, @Nullable Party authority, @Nullable String newLevy,
            @NotNull Supplier<RealtyBackend.SetLevyResult> change) {
        return CompletableFuture.supplyAsync(
                        () -> events.fireSync(new LevyChangeEvent(region, authority, newLevy, null)),
                        executorState.mainThreadExec())
                .thenComposeAsync(proceed -> {
                    if (!proceed) {
                        return CompletableFuture.completedFuture(
                                (RealtyBackend.SetLevyResult) new RealtyBackend.SetLevyResult.Cancelled());
                    }
                    return CompletableFuture.supplyAsync(change, executorState.dbExec())
                            .thenApplyAsync(result -> {
                                if (result instanceof RealtyBackend.SetLevyResult.Success success) {
                                    events.fireSync(new LevyChangedEvent(region, authority, newLevy,
                                            success.previous()));
                                }
                                return result;
                            }, executorState.mainThreadExec());
                }, executorState.mainThreadExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetLevyResult> setRegionLevy(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull String levyName) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return changeLevy(region, null, levyName,
                () -> realtyApi.setRegionLevy(regionId, worldId, ctx, levyName));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetLevyResult> clearRegionLevy(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return changeLevy(region, null, null, () -> realtyApi.clearRegionLevy(regionId, worldId, ctx));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetLevyResult> setAuthorityLevy(
            @NotNull Party authority, @NotNull ActorContext ctx, @NotNull String levyName) {
        return changeLevy(null, authority, levyName, () -> realtyApi.setAuthorityLevy(authority, ctx, levyName));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetLevyResult> clearAuthorityLevy(
            @NotNull Party authority, @NotNull ActorContext ctx) {
        return changeLevy(null, authority, null, () -> realtyApi.clearAuthorityLevy(authority, ctx));
    }

    @Override
    public @NotNull CompletableFuture<List<LevyDefinition>> listLevies() {
        return CompletableFuture.supplyAsync(realtyApi::listLevies, executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<OutboundOfferView>> listOutboundOffers(
            @NotNull Set<Party> offerers) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listOutboundOffers(offerers),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<InboundOfferView>> listInboundOffers(
            @NotNull Set<Party> titleHolders) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listInboundOffers(titleHolders),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<RealtyBackend.Placed>> listOfferers(@NotNull String regionId,
                                                                               @NotNull UUID worldId,
                                                                               @NotNull ActorContext ctx) {
        return CompletableFuture.supplyAsync(() -> realtyApi.listOfferers(regionId, worldId, ctx),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.Buyers> findBuyers(@NotNull String regionId,
                                                                       @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(() -> realtyApi.findBuyers(regionId, worldId), executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetAuthorityResult> setAuthority(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull Party authority) {
        if (holding.isPaidInto(authority)) {
            return refuseHoldingAccount();
        }
        return writeAndShow(regionId, worldId, RealtyBackend.SetAuthorityResult.Success.class,
                () -> realtyApi.setAuthority(regionId, worldId, authority));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.MapGroupResult> mapGroup(
            @NotNull String groupName, @NotNull Party.Account account) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.mapGroup(groupName, account, hasClosedAccount(groupName)),
                executorState.dbExec());
    }

    private boolean hasClosedAccount(@NotNull String groupName) {
        Party.Group group = realtyApi.findGroupParty(groupName);
        return group != null && titleOwners.of(Party.account(group.accountId(), group.accountKind()))
                instanceof TitleOwners.Owners.Archived;
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.UnmapGroupResult> unmapGroup(@NotNull String groupName) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.unmapGroup(groupName),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<GroupMapping>> listGroupMappings() {
        return CompletableFuture.supplyAsync(realtyApi::listGroupMappings, executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetPriceResult> setPrice(
            @NotNull String regionId, @NotNull UUID worldId, double price,
            @NotNull ActorContext ctx, boolean vacantOnly) {
        return writeAndShow(regionId, worldId, RealtyBackend.SetPriceResult.Success.class,
                () -> realtyApi.setPrice(regionId, worldId, price, ctx, vacantOnly));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.UnsetPriceResult> unsetPrice(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx) {
        return writeAndShow(regionId, worldId, RealtyBackend.UnsetPriceResult.Success.class,
                () -> realtyApi.unsetPrice(regionId, worldId, ctx));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetDurationResult> setDuration(
            @NotNull String regionId, @NotNull UUID worldId, long durationSeconds,
            @NotNull ActorContext ctx, boolean vacantOnly) {
        return writeAndShow(regionId, worldId, RealtyBackend.SetDurationResult.Success.class,
                () -> realtyApi.setDuration(regionId, worldId, durationSeconds, ctx, vacantOnly));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetMaxRenewalsResult> setMaxRenewals(
            @NotNull String regionId, @NotNull UUID worldId, int maxRenewals,
            @NotNull ActorContext ctx, boolean vacantOnly) {
        return writeAndShow(regionId, worldId, RealtyBackend.SetMaxRenewalsResult.Success.class,
                () -> realtyApi.setMaxRenewals(regionId, worldId, maxRenewals, ctx, vacantOnly));
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SetRentableResult> setRentable(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, boolean accepting) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.setRentable(regionId, worldId, ctx, accepting),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ProposeModificationResult> proposeModification(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx,
            @Nullable Double newPrice, @Nullable Long newDurationSeconds, @Nullable Integer newMaxExtensions) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.proposeModification(regionId, worldId, ctx,
                        newPrice, newDurationSeconds, newMaxExtensions),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> acceptModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx,
            @Nullable Integer extensionCap) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.acceptModification(regionId, worldId, ctx, extensionCap),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> rejectModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.rejectModification(regionId, worldId, ctx),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> withdrawModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.withdrawModification(regionId, worldId, ctx),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.CancelTerminationResult> cancelTermination(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.cancelTermination(regionId, worldId, ctx),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<LeaseholdModificationView>>
            listModificationsAwaitingLandlord(@NotNull Set<Party> landlords) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listModificationsAwaitingLandlord(landlords),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<List<LeaseholdModificationView>>
            listPendingModificationsByProposer(@NotNull UUID proposerId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listPendingModificationsByProposer(proposerId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RegionInfo> getRegionInfo(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getRegionInfo(regionId, worldId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<@Nullable FreeholdContractEntity> getFreeholdContract(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getFreeholdContract(regionId, worldId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<@Nullable LeaseholdContractEntity> getLeaseholdContract(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getLeaseholdContract(regionId, worldId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.ListResult> listRegions(
            @NotNull Party target, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listRegions(target, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listOwnedRegions(
            @NotNull Party target, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listOwnedRegions(target, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listAuthorityRegions(
            @NotNull Party target, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listAuthorityRegions(target, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listLandlordRegions(
            @NotNull Party target, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listLandlordRegions(target, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listRentedRegions(
            @NotNull Party target, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.listRentedRegions(target, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.HistoryResult> searchHistory(
            @NotNull String regionId, @NotNull UUID worldId,
            @Nullable String eventType, @Nullable LocalDateTime since,
            @Nullable UUID playerId, int limit, int offset) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.searchHistory(regionId, worldId, eventType, since, playerId, limit, offset),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<RealtyBackend.RegionWithState> getRegionWithState(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getRegionWithState(regionId, worldId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<@NotNull Map<String, String>> getRegionPlaceholders(
            @NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getRegionPlaceholders(regionId, worldId),
                executorState.dbExec());
    }

    // --- Region Tags ---

    @Override
    @Deprecated
    public @NotNull CompletableFuture<@NotNull List<String>> getTagIdsByRegion(
            @NotNull String worldGuardRegionId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getTagIdsByRegion(worldGuardRegionId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<@NotNull List<String>> getTagIdsByRegion(
            @NotNull String worldGuardRegionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getTagIdsByRegion(worldGuardRegionId, worldId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<@NotNull List<String>> getRegionIdsByTag(
            @NotNull String tagId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.getRegionIdsByTag(tagId),
                executorState.dbExec());
    }

    @Override
    public @NotNull CompletableFuture<Integer> countRegionsByTag(@NotNull String tagId) {
        return CompletableFuture.supplyAsync(
                () -> realtyApi.countRegionsByTag(tagId),
                executorState.dbExec());
    }

    // ═══════════════════════════════════════
    // PRIVATE HELPERS
    // ═══════════════════════════════════════

    /** A backend call's answer and, when it succeeded, the region as it is now stored. */
    private record Shown<T>(@NotNull T result, @Nullable RealtyBackend.RegionWithState stored) {}

    /**
     * Database thread: the region's stored state and placeholders, read after a committed write so
     * its flags and signs can show them. Returns {@code null} when the region cannot be read: the
     * write has committed, so a failed read only costs the redraw, not the answer.
     */
    private @Nullable RealtyBackend.RegionWithState readStoredState(@NotNull String regionId,
                                                                    @NotNull UUID worldId) {
        try {
            return realtyApi.getRegionWithState(regionId, worldId);
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Could not read region " + regionId + " to redraw its flags and signs", ex);
            return null;
        }
    }

    /**
     * Redraws the region's flags and signs from its stored state, for changes made outside this
     * class such as the scheduler ending an auction. The read waits its turn on the region, as
     * {@link #writeAndShow} does. A region that cannot be read is skipped.
     */
    public @NotNull CompletableFuture<Void> redrawFromStore(@NotNull String regionId, @NotNull UUID worldId) {
        return serializeByRegion(regionId, worldId, () -> CompletableFuture.supplyAsync(
                        () -> readStoredState(regionId, worldId), executorState.dbExec()))
                .thenAcceptAsync(stored -> showStoredState(regionId, worldId, stored), executorState.mainThreadExec());
    }

    /** Database thread: {@code result}, with the region's stored state when {@code succeeded}. */
    private <T> @NotNull Shown<T> shown(@NotNull T result, boolean succeeded,
                                        @NotNull String regionId, @NotNull UUID worldId) {
        return new Shown<>(result, succeeded ? readStoredState(regionId, worldId) : null);
    }

    /**
     * Main thread: rewrites the region's flags and redraws its loaded signs from {@code stored}.
     * Flag values such as a greeting can show any placeholder, so every write that changes one
     * calls this, not only a change of state. Does nothing when {@code stored} is null or the world
     * is not loaded; a region WorldGuard no longer has still gets its signs redrawn.
     */
    private void showStoredState(@NotNull String regionId, @NotNull UUID worldId,
                                 @Nullable RealtyBackend.RegionWithState stored) {
        World world = server.getWorld(worldId);
        if (stored != null && world != null) {
            show(world, regionId, WorldGuardRegionResolver.resolve(server, worldId, regionId), stored);
        }
    }

    /** Main thread: as {@link #showStoredState(String, UUID, RealtyBackend.RegionWithState)}, for a region in hand. */
    private void showStoredState(@NotNull WorldGuardRegion region, @Nullable RealtyBackend.RegionWithState stored) {
        if (stored != null) {
            show(region.world(), region.region().getId(), region, stored);
        }
    }

    /** A failure is logged and never reaches the caller, whose write has already committed. */
    private void show(@NotNull World world, @NotNull String regionId, @Nullable WorldGuardRegion region,
                      @NotNull RealtyBackend.RegionWithState stored) {
        try {
            if (region != null) {
                regionProfileService.applyFlags(region, stored.state(), stored.placeholders());
            }
            signTextApplicator.updateLoadedSigns(world, regionId, stored.state(), stored.placeholders());
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Could not redraw the flags and signs of region " + regionId, ex);
        }
    }

    /**
     * Runs a write of a region's terms or authority and, when it answers with {@code successType},
     * shows what is now stored, see {@link #showStoredState}. The returned future completes on
     * the main thread with the write's own answer.
     *
     * <p>The write waits its turn on the region, see {@link #serializeByRegion}. The redraw is
     * left out of that turn: it always hops to the main thread, which is what makes the future
     * complete there whichever thread the turn came up on.
     */
    private <T> @NotNull CompletableFuture<T> writeAndShow(@NotNull String regionId,
                                                           @NotNull UUID worldId,
                                                           @NotNull Class<? extends T> successType,
                                                           @NotNull Supplier<T> write) {
        return serializeByRegion(regionId, worldId, () -> CompletableFuture.supplyAsync(() -> {
            T result = write.get();
            return shown(result, successType.isInstance(result), regionId, worldId);
        }, executorState.dbExec())).thenApplyAsync(shown -> {
            showStoredState(regionId, worldId, shown.stored());
            return shown.result();
        }, executorState.mainThreadExec());
    }

    private void updateChildLandlords(@NotNull String parentRegionId,
                                      @NotNull World world,
                                      @NotNull Party newLandlord) {
        RegionManager regionManager = regionManager(world);
        if (regionManager == null) {
            return;
        }
        ProtectedRegion parent = regionManager.getRegion(parentRegionId);
        if (parent == null) {
            return;
        }
        List<String> childIds = new ArrayList<>();
        for (ProtectedRegion region : regionManager.getRegions().values()) {
            if (parent.equals(region.getParent())) {
                childIds.add(region.getId());
            }
        }
        if (childIds.isEmpty()) {
            return;
        }
        UUID worldId = world.getUID();
        logFailure(CompletableFuture.runAsync(
                        () -> realtyApi.updateSubregionLandlords(childIds, worldId, newLandlord),
                        executorState.dbExec())
                        .thenRun(() -> childIds.forEach(childId -> releaseFromOldLandlord(childId, worldId))),
                () -> "make " + newLandlord + " the landlord of the subregions of " + parentRegionId);
    }

    /**
     * Takes the old landlord's people out of a subregion nobody rents. In the subregion's own turn, so that
     * a tenancy starting now is either seen, or starts after and brings its own owner.
     */
    private void releaseFromOldLandlord(@NotNull String childId, @NotNull UUID worldId) {
        logFailure(serializeByRegion(childId, worldId, () -> CompletableFuture
                        .supplyAsync(() -> {
                            RealtyBackend.RegionWithState stored = readStoredState(childId, worldId);
                            if (isVacant(stored)) {
                                clearAccess(childId, worldId);
                            }
                            return stored;
                        }, executorState.dbExec())
                        .thenAcceptAsync(stored -> ifInWorldGuard(childId, worldId, "The landlord of " + childId
                                + " changed", child -> clearVacant(child.region(), stored)),
                                executorState.mainThreadExec())),
                () -> "take the old landlord's people out of subregion " + childId);
    }

    /**
     * Leaves a leasehold nobody rents without owners or members of its own: its landlord acts through the
     * contract, and one named here would keep the region after losing it. Main thread.
     */
    private static void clearVacant(@NotNull ProtectedRegion region, @Nullable RealtyBackend.RegionWithState stored) {
        if (isVacant(stored)) {
            region.getOwners().clear();
            region.getMembers().clear();
        }
    }

    private static boolean isVacant(@Nullable RealtyBackend.RegionWithState stored) {
        return stored != null && stored.state() == RegionState.FOR_LEASE;
    }

    /** The selection's shape, or for a shape Realty does not create, its bounding box. */
    private static @NotNull ProtectedRegion createProtectedRegion(@NotNull String name,
                                                                    @NotNull Region selection) {
        return SubregionSelectionValidator.toProtectedRegion(name, selection).orElseGet(() ->
                new ProtectedCuboidRegion(name, selection.getMinimumPoint(), selection.getMaximumPoint()));
    }
}
