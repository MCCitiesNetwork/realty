package io.github.md5sha256.realty.api;

import com.sk89q.worldedit.regions.Region;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdModificationView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.database.entity.RealtySignEntity;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public interface RealtyPaperApi {

    /**
     * Replaces the safe-teleport-location predicate used when finding a safe
     * block to teleport a player to. Adapter modules (e.g. an EssentialsX
     * integration) call this once during their own startup.
     *
     * @param predicate predicate that tests the feet-level block; returns
     *                  {@code true} if safe to teleport to
     */
    void setSafeBlockPredicate(@NotNull Predicate<Block> predicate);

    /**
     * Player name and UUID resolution backed by the server's usercache and Realty's profile cache.
     * Modules and other plugins should use this rather than {@code Bukkit.getOfflinePlayer}.
     */
    @NotNull PlayerNameService playerNameService();

    /**
     * Display names of Treasury accounts, for modules that cannot reach Treasury themselves.
     * Every name is empty on a server without Treasury.
     */
    @NotNull AccountNameService accountNameService();

    /**
     * Builds the context of a player acting on {@code region}: which parties the player may act
     * for, and which of them the player may hand to another party. Every method of this API that
     * takes an {@link ActorContext} should be given one built here. Use it rather than
     * {@link ActorContext#player}, which knows no account and no group, so that a manager of an
     * account or group landlord is refused as a stranger and the conflict-of-interest rule is
     * not applied to an authority the player acts for.
     *
     * <p>The parties tested are the region's landlord and authority, plus {@code extra}: pass
     * the party the player is about to assign, if any. Treasury and the permission plugin are
     * asked on Realty's database thread, and the future completes there.</p>
     *
     * @param player the acting player
     * @param bypass whether the player holds the admin permission of the action, which lets
     *               them act for any party
     * @param region the region the action concerns
     * @param extra  further parties to test, such as a new landlord being assigned
     */
    @NotNull CompletableFuture<ActorContext> actorContext(@NotNull OfflinePlayer player,
                                                          boolean bypass,
                                                          @NotNull WorldGuardRegion region,
                                                          @NotNull Party... extra);

    // ═══════════════════════════════════════════════════
    // COMPLEX OPERATIONS (economy + WG + signs/flags)
    // ═══════════════════════════════════════════════════

    // --- Buy ---

    sealed interface BuyResult {
        /** The player is not an authorizer of the party named. Nothing was recorded or moved. */
        record NotAuthorizedToSpend(@NotNull Party party) implements BuyResult {}
        /**
         * @param fees the fees on the sale, as paid
         */
        record Success(double price, @NotNull String regionId,
                       @Nullable Party previousTitleHolder, @NotNull FeeQuote fees) implements BuyResult {}
        record NoFreeholdContract(@NotNull String regionId) implements BuyResult {}
        record NotForSale(@NotNull String regionId) implements BuyResult {}
        record IsAuthority() implements BuyResult {}
        record IsTitleHolder() implements BuyResult {}
        record InsufficientFunds(double price, double balance) implements BuyResult {}
        record PaymentFailed(@NotNull String error) implements BuyResult {}
        record TransferFailed(@NotNull String regionId) implements BuyResult {}
        record Error(@NotNull String message) implements BuyResult {}
    }

    /**
     * Buys the region at its asking price. See {@link RealtyBackend#executeBuy} for the
     * conflict-of-interest rule.
     *
     * @param ctx            the player buying
     * @param buyer          who pays and receives the title, whose money the player must be allowed to spend
     * @param bypassConflict whether the player holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull CompletableFuture<BuyResult> buy(@NotNull WorldGuardRegion region,
                                               @NotNull ActorContext ctx,
                                               @NotNull Party buyer,
                                               boolean bypassConflict);

    /** {@link #buy(WorldGuardRegion, ActorContext, Party, boolean)} as the player themself. */
    default @NotNull CompletableFuture<BuyResult> buy(@NotNull WorldGuardRegion region,
                                                       @NotNull ActorContext buyer,
                                                       boolean bypassConflict) {
        UUID player = buyer.player();
        if (player == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("buying needs a player"));
        }
        return buy(region, buyer, Party.personal(player), bypassConflict);
    }

    // --- Rent ---

    sealed interface RentResult {
        record Success(double price, long durationSeconds, @NotNull String regionId,
                       @NotNull Party landlord) implements RentResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements RentResult {}
        record AlreadyOccupied(@NotNull String regionId) implements RentResult {}
        record NotAcceptingTenants(@NotNull String regionId) implements RentResult {}
        record InsufficientFunds(double price, double balance) implements RentResult {}
        record PaymentFailed(@NotNull String error) implements RentResult {}
        record UpdateFailed(@NotNull String regionId) implements RentResult {}
        record Error(@NotNull String message) implements RentResult {}
    }

    @NotNull CompletableFuture<RentResult> rent(@NotNull WorldGuardRegion region,
                                                 @NotNull UUID tenantId);

    // --- Unrent ---

    sealed interface UnrentResult {
        record Success(double refund, @NotNull String regionId,
                       @NotNull Party landlord) implements UnrentResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements UnrentResult {}
        /** The lease is scheduled for termination and can only end on the effective date. */
        record Terminating(@NotNull String regionId) implements UnrentResult {}
        record RefundFailed(@NotNull String error) implements UnrentResult {}
        record UpdateFailed(@NotNull String regionId) implements UnrentResult {}
        record Error(@NotNull String message) implements UnrentResult {}
    }

    @NotNull CompletableFuture<UnrentResult> unrent(@NotNull WorldGuardRegion region,
                                                     @NotNull UUID tenantId);

    // --- Extend ---

    sealed interface ExtendResult {
        record Success(double price, @NotNull String regionId) implements ExtendResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements ExtendResult {}
        record NoExtensionsRemaining(@NotNull String regionId) implements ExtendResult {}
        record Terminating(@NotNull String regionId) implements ExtendResult {}
        record InsufficientFunds(double price, double balance) implements ExtendResult {}
        record PaymentFailed(@NotNull String error) implements ExtendResult {}
        record UpdateFailed(@NotNull String regionId) implements ExtendResult {}
        record Error(@NotNull String message) implements ExtendResult {}
    }

    @NotNull CompletableFuture<ExtendResult> extend(@NotNull WorldGuardRegion region,
                                                     @NotNull UUID tenantId);

    // --- Terminate (with notice) ---

    sealed interface TerminateResult {
        /** {@code charged} is any forced-extension rent the tenant paid to cover the notice period. */
        record Success(@NotNull String regionId, @NotNull LocalDateTime effectiveDate, double charged,
                       @NotNull Party landlord, @NotNull Party tenant,
                       @NotNull String terminatedByRole) implements TerminateResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements TerminateResult {}
        record NotOccupied(@NotNull String regionId) implements TerminateResult {}
        record AlreadyTerminating(@NotNull String regionId) implements TerminateResult {}
        record NotAuthorized(@NotNull String regionId) implements TerminateResult {}
        record InsufficientFunds(double price, double balance) implements TerminateResult {}
        record PaymentFailed(@NotNull String error) implements TerminateResult {}
        record UpdateFailed(@NotNull String regionId) implements TerminateResult {}
        record Error(@NotNull String message) implements TerminateResult {}
    }

    /**
     * Schedules an early termination of {@code region}'s lease, honouring the configured minimum notice.
     * The initiating role is derived from {@code ctx}: the tenant first, then a manager of the landlord
     * (or an admin, who acts as the landlord); a tenant pays for any whole extensions needed to cover the notice, a landlord
     * does not. When {@code immediate} is true the notice is skipped (the lease ends at once and the tenant
     * is refunded all remaining prepaid time) — a staff power, gated by the caller.
     */
    @NotNull CompletableFuture<TerminateResult> terminate(@NotNull WorldGuardRegion region,
                                                          @NotNull ActorContext ctx,
                                                          boolean immediate);

    // --- PayBid ---

    sealed interface PayBidResult {
        /** The player is not an authorizer of the party named. Nothing was recorded or moved. */
        record NotAuthorizedToSpend(@NotNull Party party) implements PayBidResult {}
        record Success(double amount, double newTotal, double remaining,
                       @NotNull String regionId) implements PayBidResult {}
        /**
         * @param fees the fees on the sale, as locked when the winner began paying
         */
        record FullyPaid(double amount, @NotNull String regionId,
                         @Nullable Party previousTitleHolder, @NotNull FeeQuote fees) implements PayBidResult {}
        /**
         * The final instalment was paid, but the ownership transfer could not be applied now.
         * Realty finishes the sale on a later scheduler run; nothing more is owed.
         *
         * @param paidToSeller whether the payment began before sale fees, so its money went to the
         *                     seller; otherwise it is held until the sale finishes
         */
        record FinalizePending(double amount, @NotNull String regionId, boolean paidToSeller)
                implements PayBidResult {}
        /** The amount is zero or less once rounded to cents. Nothing was recorded or moved. */
        record InvalidAmount(double amount) implements PayBidResult {}
        record NoPaymentRecord(@NotNull String regionId) implements PayBidResult {}
        record PaymentExpired(@NotNull String regionId) implements PayBidResult {}
        record ExceedsAmountOwed(double amount, double amountOwed,
                                 @NotNull String regionId) implements PayBidResult {}
        record InsufficientFunds(double balance) implements PayBidResult {}
        /**
         * Realty's holding account cannot be used, as when it is archived or not set up, so the
         * instalment was refused and nothing moved. The payment's deadline is paused until an
         * admin fixes the account.
         */
        record HoldingPaused(@NotNull String regionId) implements PayBidResult {}
        record PaymentFailed(@NotNull String error) implements PayBidResult {}
        record TransferFailed() implements PayBidResult {}
        record Error(@NotNull String message) implements PayBidResult {}
    }

    /**
     * Pays towards a won auction. The amount is rounded to cents, half up. The payment that clears
     * the amount owed transfers the title and fires {@link io.github.md5sha256.realty.api.event.AuctionWonPurchaseEvent}.
     */
    @NotNull CompletableFuture<PayBidResult> payBid(@NotNull WorldGuardRegion region,
                                                     @NotNull ActorContext ctx,
                                                     @NotNull Party bidder,
                                                     double amount);

    /** {@link #payBid(WorldGuardRegion, ActorContext, Party, double)} for a player's own bid. */
    default @NotNull CompletableFuture<PayBidResult> payBid(@NotNull WorldGuardRegion region,
                                                             @NotNull UUID bidderId,
                                                             double amount) {
        return payBid(region, ActorContext.player(bidderId, false), Party.personal(bidderId), amount);
    }

    // --- PayOffer ---

    sealed interface PayOfferResult {
        /** The player is not an authorizer of the party named. Nothing was recorded or moved. */
        record NotAuthorizedToSpend(@NotNull Party party) implements PayOfferResult {}
        record Success(double amount, double newTotal, double remaining,
                       @NotNull String regionId) implements PayOfferResult {}
        /**
         * @param fees the fees on the sale, as locked when the offer was accepted
         */
        record FullyPaid(double amount, @NotNull String regionId,
                         @Nullable Party previousTitleHolder, @NotNull FeeQuote fees) implements PayOfferResult {}
        /**
         * The final instalment was paid, but the ownership transfer could not be applied now.
         * Realty finishes the sale on a later scheduler run; nothing more is owed.
         *
         * @param paidToSeller whether the payment began before sale fees, so its money went to the
         *                     seller; otherwise it is held until the sale finishes
         */
        record FinalizePending(double amount, @NotNull String regionId, boolean paidToSeller)
                implements PayOfferResult {}
        /** The amount is zero or less once rounded to cents. Nothing was recorded or moved. */
        record InvalidAmount(double amount) implements PayOfferResult {}
        record NoPaymentRecord(@NotNull String regionId) implements PayOfferResult {}
        record PaymentExpired(@NotNull String regionId) implements PayOfferResult {}
        record ExceedsAmountOwed(double amount, double amountOwed,
                                 @NotNull String regionId) implements PayOfferResult {}
        record InsufficientFunds(double balance) implements PayOfferResult {}
        /**
         * Realty's holding account cannot be used, as when it is archived or not set up, so the
         * instalment was refused and nothing moved. The payment's deadline is paused until an
         * admin fixes the account.
         */
        record HoldingPaused(@NotNull String regionId) implements PayOfferResult {}
        record PaymentFailed(@NotNull String error) implements PayOfferResult {}
        record TransferFailed() implements PayOfferResult {}
        record Error(@NotNull String message) implements PayOfferResult {}
    }

    /**
     * Pays towards an accepted offer. The amount is rounded to cents, half up. The payment that
     * clears the amount owed transfers the title and fires {@link io.github.md5sha256.realty.api.event.OfferPurchaseCompletedEvent}.
     */
    @NotNull CompletableFuture<PayOfferResult> payOffer(@NotNull WorldGuardRegion region,
                                                         @NotNull ActorContext ctx,
                                                         @NotNull Party offerer,
                                                         double amount);

    /** {@link #payOffer(WorldGuardRegion, ActorContext, Party, double)} for a player's own offer. */
    default @NotNull CompletableFuture<PayOfferResult> payOffer(@NotNull WorldGuardRegion region,
                                                                 @NotNull UUID offererId,
                                                                 double amount) {
        return payOffer(region, ActorContext.player(offererId, false), Party.personal(offererId), amount);
    }

    // --- SetTitleHolder ---

    sealed interface SetTitleHolderResult {
        record Success(@Nullable Party previousTitleHolder,
                       @NotNull String regionId) implements SetTitleHolderResult {}
        record NoFreeholdContract(@NotNull String regionId) implements SetTitleHolderResult {}
        /** The actor may not give away the region's title, or may not give it to the new holder. */
        record NotAuthorized(@NotNull String regionId) implements SetTitleHolderResult {}
        /**
         * The holder would not change: the new holder already holds the title, or
         * {@code setTitleHolder} was asked to clear a title nobody holds.
         */
        record NoChange(@NotNull String regionId) implements SetTitleHolderResult {}
        /**
         * A buyer is paying for the region through a won auction or an accepted offer, so the
         * title may not change hands until that sale finishes or falls through.
         */
        record SaleInPayment(@NotNull String regionId) implements SetTitleHolderResult {}
        record UpdateFailed(@NotNull String regionId) implements SetTitleHolderResult {}
        record Error(@NotNull String message) implements SetTitleHolderResult {}
    }

    /**
     * Sets the title holder, or clears it when {@code titleHolder} is {@code null}, as the console
     * does: no check of who is acting.
     */
    default @NotNull CompletableFuture<SetTitleHolderResult> setTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder) {
        return setTitleHolder(region, titleHolder, ActorContext.console());
    }

    /**
     * Sets the title holder, or clears it when {@code titleHolder} is {@code null}. A new
     * holder that is an account gives the region to everyone who is its member or authorizer.
     *
     * @param ctx who is acting; unless they bypass the check they must be the title holder, or an
     *            authorizer of the account or group that is (a manager of the authority while there
     *            is none), and manage {@code titleHolder} when it is an account or group. A refusal
     *            gives {@link SetTitleHolderResult.NotAuthorized} and changes nothing.
     */
    @NotNull CompletableFuture<SetTitleHolderResult> setTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder, @NotNull ActorContext ctx);

    /**
     * @deprecated use {@link #setTitleHolder(WorldGuardRegion, Party)}. Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    default @NotNull CompletableFuture<SetTitleHolderResult> setTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable UUID titleHolderId) {
        return setTitleHolder(region, titleHolderId == null ? null : Party.personal(titleHolderId));
    }

    // --- TransferTitleHolder (sets title holder and clears price) ---

    /**
     * Sets the title holder and clears the asking price. Who may is as for
     * {@link #setTitleHolder(WorldGuardRegion, Party, ActorContext)}.
     */
    @NotNull CompletableFuture<SetTitleHolderResult> transferTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder, @NotNull ActorContext ctx);

    /** Sets the title holder and clears the asking price, as the console does: no check of who is acting. */
    default @NotNull CompletableFuture<SetTitleHolderResult> transferTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable Party titleHolder) {
        return transferTitleHolder(region, titleHolder, ActorContext.console());
    }

    /**
     * @deprecated use {@link #transferTitleHolder(WorldGuardRegion, Party)}. Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    default @NotNull CompletableFuture<SetTitleHolderResult> transferTitleHolder(
            @NotNull WorldGuardRegion region, @Nullable UUID titleHolderId) {
        return transferTitleHolder(region, titleHolderId == null ? null : Party.personal(titleHolderId));
    }

    // --- SetTenant ---

    sealed interface SetTenantResult {
        record Success(@Nullable Party previousTenant, @NotNull Party landlord,
                       @NotNull String regionId) implements SetTenantResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements SetTenantResult {}
        /** The actor does not manage the lease's landlord. */
        record NotAuthorized(@NotNull String regionId) implements SetTenantResult {}
        /** The lease has a tenant and the change was asked for only while it has none. */
        record Occupied(@NotNull String regionId) implements SetTenantResult {}
        /** The tenant would not change: the new tenant is already the tenant, or there is no tenant to clear. */
        record NoChange(@NotNull String regionId) implements SetTenantResult {}
        record UpdateFailed(@NotNull String regionId) implements SetTenantResult {}
        record Error(@NotNull String message) implements SetTenantResult {}
    }

    /**
     * Sets the tenant, or clears it when {@code tenant} is {@code null}, as the console does: no
     * check of who is acting and no tenancy condition.
     */
    default @NotNull CompletableFuture<SetTenantResult> setTenant(
            @NotNull WorldGuardRegion region, @Nullable Party tenant) {
        return setTenant(region, tenant, ActorContext.console(), false);
    }

    /**
     * Sets the tenant, or clears it when {@code tenant} is {@code null}. Only a player can rent
     * in this version: any other party fails the future with an {@link IllegalArgumentException}.
     *
     * @param ctx        who is acting; they must manage the landlord unless they bypass the check.
     *                   A refusal gives {@link SetTenantResult.NotAuthorized} and changes nothing.
     * @param vacantOnly whether a lease that has a tenant refuses the change
     *                   ({@link SetTenantResult.Occupied}), even for a bypassing actor
     */
    @NotNull CompletableFuture<SetTenantResult> setTenant(
            @NotNull WorldGuardRegion region, @Nullable Party tenant,
            @NotNull ActorContext ctx, boolean vacantOnly);

    /**
     * @deprecated use {@link #setTenant(WorldGuardRegion, Party)}. Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    default @NotNull CompletableFuture<SetTenantResult> setTenant(
            @NotNull WorldGuardRegion region, @Nullable UUID tenantId) {
        return setTenant(region, tenantId == null ? null : Party.personal(tenantId));
    }

    // --- SetLandlord ---

    sealed interface SetLandlordResult {
        record Success(@NotNull Party previousLandlord,
                       @NotNull String regionId) implements SetLandlordResult {}
        record NoLeaseholdContract(@NotNull String regionId) implements SetLandlordResult {}
        /** The lease has a tenant and the change was asked for only while it has none. */
        record Occupied(@NotNull String regionId) implements SetLandlordResult {}
        /** The landlord would not change: the new landlord is already the landlord. */
        record NoChange(@NotNull String regionId) implements SetLandlordResult {}
        record UpdateFailed(@NotNull String regionId) implements SetLandlordResult {}
        /** The actor may not hand the current landlord's role to another party. */
        record NotAllowedToReassign(@NotNull Party current) implements SetLandlordResult {}
        /** The actor does not manage the party the role would go to. */
        record NotAllowedToAssign(@NotNull Party requested) implements SetLandlordResult {}
        record Error(@NotNull String message) implements SetLandlordResult {}
    }

    /**
     * Sets the landlord as the console does: the assignment rules are bypassed.
     */
    default @NotNull CompletableFuture<SetLandlordResult> setLandlord(
            @NotNull WorldGuardRegion region, @NotNull Party landlord) {
        return setLandlord(region, landlord, ActorContext.console(), false);
    }

    /**
     * Sets the landlord on behalf of {@code ctx}, with no tenancy condition. See
     * {@link RealtyBackend#setLandlord} for the rules.
     */
    default @NotNull CompletableFuture<SetLandlordResult> setLandlord(
            @NotNull WorldGuardRegion region, @NotNull Party landlord, @NotNull ActorContext ctx) {
        return setLandlord(region, landlord, ctx, false);
    }

    /**
     * Sets the landlord on behalf of {@code ctx}. See {@link RealtyBackend#setLandlord} for the rules.
     *
     * @param ctx        who is acting; the rules are bypassed when it bypasses
     * @param vacantOnly whether a lease that has a tenant refuses the change
     *                   ({@link SetLandlordResult.Occupied}), even for a bypassing actor
     */
    @NotNull CompletableFuture<SetLandlordResult> setLandlord(
            @NotNull WorldGuardRegion region, @NotNull Party landlord,
            @NotNull ActorContext ctx, boolean vacantOnly);

    // --- Delete ---

    sealed interface DeleteResult {
        record Success() implements DeleteResult {}
        record NotRegistered() implements DeleteResult {}
        record WorldGuardSaveError(@NotNull String error) implements DeleteResult {}
        record Error(@NotNull String message) implements DeleteResult {}
    }

    @NotNull CompletableFuture<DeleteResult> deleteRegion(
            @NotNull WorldGuardRegion region, boolean includeWorldGuard);

    // --- Delete Subregion ---

    sealed interface DeleteSubregionResult {
        /** The subregion had no tenant and is gone, with its WorldGuard region. */
        record Deleted() implements DeleteSubregionResult {}
        /**
         * The subregion is rented by {@code tenantId} and was already being terminated: it is
         * deleted once that termination takes effect at {@code effectiveDate}.
         */
        record Scheduled(@NotNull LocalDateTime effectiveDate, @NotNull UUID tenantId)
                implements DeleteSubregionResult {}
        /**
         * The subregion is rented by {@code tenantId}: this call started {@code termination}, and
         * the subregion is deleted once it takes effect at {@code effectiveDate}. The caller can
         * announce the termination as {@code terminate} would.
         */
        record ScheduledWithTermination(@NotNull LocalDateTime effectiveDate, @NotNull UUID tenantId,
                                        @NotNull TerminateResult.Success termination)
                implements DeleteSubregionResult {}
        record AlreadyScheduled(@NotNull LocalDateTime effectiveDate) implements DeleteSubregionResult {}
        /** This call started a termination, but the deletion mark was then refused. The termination stands. */
        record TerminatedNotMarked(@NotNull TerminateResult.Success termination) implements DeleteSubregionResult {}
        /** The termination a rented subregion needs could not be scheduled, for {@code reason}. */
        record TerminationFailed(@NotNull TerminateResult reason) implements DeleteSubregionResult {}
        /** Not a leasehold whose WorldGuard parent is a registered freehold. */
        record NotSubregion() implements DeleteSubregionResult {}
        record NotAuthorized() implements DeleteSubregionResult {}
        /** The lease changed while this ran, for example its termination was cancelled; try again. */
        record UpdateFailed(@NotNull String regionId) implements DeleteSubregionResult {}
        /** The Realty rows are gone, but the WorldGuard region could not be saved as removed. */
        record WorldGuardSaveError(@NotNull String error) implements DeleteSubregionResult {}
        record Error(@NotNull String message) implements DeleteSubregionResult {}
    }

    /**
     * Deletes a subregion: a leasehold whose WorldGuard parent is a registered freehold. With no
     * tenant it is deleted at once, with its WorldGuard region. With a tenant it is marked to be
     * deleted when the lease ends, after starting a landlord termination with notice if none is
     * under way. Only a manager of the landlord may, unless {@code ctx} bypasses. Call it on the
     * main thread.
     */
    @NotNull CompletableFuture<DeleteSubregionResult> deleteSubregion(@NotNull WorldGuardRegion region,
                                                                      @NotNull ActorContext ctx);

    sealed interface CancelSubregionDeleteResult {
        record Success() implements CancelSubregionDeleteResult {}
        record NotScheduled() implements CancelSubregionDeleteResult {}
        record NotAuthorized() implements CancelSubregionDeleteResult {}
        record NotSubregion() implements CancelSubregionDeleteResult {}
        /** The lease changed while this ran; try again. */
        record UpdateFailed(@NotNull String regionId) implements CancelSubregionDeleteResult {}
    }

    /**
     * Cancels a subregion's scheduled delete and opens it to tenants again. Any termination stands.
     * Call it on the main thread.
     */
    @NotNull CompletableFuture<CancelSubregionDeleteResult> cancelSubregionDelete(@NotNull WorldGuardRegion region,
                                                                                  @NotNull ActorContext ctx);

    // --- Rename ---

    sealed interface RenameRegionResult {
        /**
         * @param region             the region under its new name; the WorldGuard region with the
         *                           old name no longer exists
         * @param oldName            the name it had
         * @param tenantId           the tenant of the region's lease, if it is rented
         * @param leftGroupedProfile whether a grouped profile in the configuration lists the old
         *                           name, and so no longer applies to the region
         */
        record Renamed(@NotNull WorldGuardRegion region, @NotNull String oldName,
                       @NotNull Optional<UUID> tenantId, boolean leftGroupedProfile) implements RenameRegionResult {}
        /** Renamed, but WorldGuard could not save. It holds the change and writes it on its next save. */
        record WorldGuardSaveError(@NotNull Renamed renamed, @NotNull String error)
                implements RenameRegionResult {}
        /** The new name has characters a region name may not have. */
        record InvalidName() implements RenameRegionResult {}
        record SameName() implements RenameRegionResult {}
        record NameTaken() implements RenameRegionResult {}
        /** A listener cancelled the {@code RegionRenameEvent}. */
        record Cancelled() implements RenameRegionResult {}
        /** The region is not registered with Realty. */
        record NotRegistered() implements RenameRegionResult {}
        record NotAuthorized() implements RenameRegionResult {}
        /** The WorldGuard region is neither a cuboid nor a polygon. */
        record UnsupportedRegion() implements RenameRegionResult {}
        /** A schematic capture of the region is running. */
        record CaptureRunning() implements RenameRegionResult {}
        record Error(@NotNull String message) implements RenameRegionResult {}
    }

    /**
     * Renames a registered region and keeps everything attached to it: contracts, history, tags,
     * signs, schematic and fees, and the WorldGuard region's shape, owners, members, flags,
     * priority, parent and children. Region names are lower case, so {@code newName} is
     * lower-cased. Without a bypass, the region must be a subregion (a leasehold whose WorldGuard
     * parent is a registered freehold) whose landlord the actor manages.
     *
     * <p>Once the name is known to be valid, different and free in WorldGuard, it fires a
     * cancellable {@code RegionRenameEvent} with the lower-cased name. After the rename it fires
     * {@code RegionRenamedEvent}. The actor of both is {@code ctx}'s player.</p>
     *
     * <p>The database is renamed first, then WorldGuard. If a WorldGuard region with the new name
     * appeared in between, the database rename is reversed and the result is {@code NameTaken}.
     * The reversal puts back the region's name, history and tags. It cannot separate history that
     * a region deleted earlier left under the new name: that history ends up under the old name.</p>
     *
     * <p>Call it on the main thread.</p>
     */
    @NotNull CompletableFuture<RenameRegionResult> renameRegion(@NotNull WorldGuardRegion region,
                                                                @NotNull String newName,
                                                                @NotNull ActorContext ctx);

    // --- Redefine ---

    sealed interface RedefineRegionResult {
        /**
         * @param region         the region with its new shape; the WorldGuard region with the old
         *                       shape is no longer in WorldGuard
         * @param oldVolume      the blocks the old shape held
         * @param newVolume      the blocks the new shape holds
         * @param occupantId     the tenant of a leasehold, or else the title holder of a freehold
         * @param captureRemoved whether a captured schematic of the region was deleted
         */
        record Redefined(@NotNull WorldGuardRegion region, long oldVolume, long newVolume,
                         @NotNull Optional<UUID> occupantId, boolean captureRemoved) implements RedefineRegionResult {}
        /** Redefined, but WorldGuard could not save. It holds the change and writes it on its next save. */
        record WorldGuardSaveError(@NotNull Redefined redefined, @NotNull String error)
                implements RedefineRegionResult {}
        /** The selection is neither a cuboid nor a polygon. */
        record UnsupportedSelection() implements RedefineRegionResult {}
        /** The selection is in another world than the region. */
        record WrongWorld() implements RedefineRegionResult {}
        /** The selection has the region's current shape. */
        record SameShape() implements RedefineRegionResult {}
        /** A subregion's new shape has fewer blocks than the configured minimum. */
        record TooSmall(long volume, int minVolume) implements RedefineRegionResult {}
        /** A subregion's new shape leaves its parent freehold. */
        record OutsideParent(@NotNull String parentId) implements RedefineRegionResult {}
        /** A subregion's new shape overlaps another subregion of the same parent. */
        record OverlapsSibling(@NotNull String siblingId) implements RedefineRegionResult {}
        /** The new shape leaves a child region of the region outside. */
        record ChildOutside(@NotNull String childId) implements RedefineRegionResult {}
        /** The region is not registered with Realty. */
        record NotRegistered() implements RedefineRegionResult {}
        record NotAuthorized() implements RedefineRegionResult {}
        /** Without a bypass, a rented subregion cannot be redefined. */
        record Occupied() implements RedefineRegionResult {}
        /** A listener cancelled the {@code RegionRedefineEvent}. */
        record Cancelled() implements RedefineRegionResult {}
        /** The WorldGuard region is neither a cuboid nor a polygon. */
        record UnsupportedRegion() implements RedefineRegionResult {}
        /** A schematic capture of the region is running. */
        record CaptureRunning() implements RedefineRegionResult {}
        record Error(@NotNull String message) implements RedefineRegionResult {}
    }

    /**
     * Changes a registered region's shape to {@code selection} and keeps everything else: its id,
     * contracts, history and tags, and the WorldGuard region's owners, members, flags, priority,
     * parent and children. Without a bypass, the region must be a subregion (a leasehold whose
     * WorldGuard parent is a registered freehold) whose landlord the actor manages, and it must
     * have no tenant.
     *
     * <p>Whoever acts, the selection must be a cuboid or a polygon in the region's world (a
     * selection that names another world is refused) and differ from the current shape. A
     * subregion's new shape must lie inside its parent, overlap no sibling and keep the configured
     * minimum volume. Every child region must lie inside the new shape. A region being captured is
     * refused.</p>
     *
     * <p>Once every check has passed it fires a cancellable {@code RegionRedefineEvent}, swaps the
     * shape in WorldGuard, deletes the region's captured schematic, and fires
     * {@code RegionRedefinedEvent}. The actor of both is {@code ctx}'s player.</p>
     *
     * <p>Call it on the main thread.</p>
     */
    @NotNull CompletableFuture<RedefineRegionResult> redefineRegion(@NotNull WorldGuardRegion region,
                                                                    @NotNull Region selection,
                                                                    @NotNull ActorContext ctx);

    // --- Create/Register Freehold ---

    sealed interface CreateFreeholdResult {
        record Success(@NotNull String regionId) implements CreateFreeholdResult {}
        record AlreadyRegistered(@NotNull String regionId) implements CreateFreeholdResult {}
        record Error(@NotNull String message) implements CreateFreeholdResult {}
    }

    /**
     * Creates a freehold, held by {@code titleHolder} or by nobody when it is {@code null}. Only
     * a player can hold a title in this version: any other party fails the future with an
     * {@link IllegalArgumentException}.
     */
    @NotNull CompletableFuture<CreateFreeholdResult> createFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable Party titleHolder);

    /**
     * @deprecated use {@link #createFreehold(WorldGuardRegion, Double, Party, Party)}. Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    default @NotNull CompletableFuture<CreateFreeholdResult> createFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable UUID titleHolder) {
        return createFreehold(region, price, authority, titleHolder == null ? null : Party.personal(titleHolder));
    }

    /**
     * Registers an existing WorldGuard region as a freehold. See
     * {@link #createFreehold(WorldGuardRegion, Double, Party, Party)} for the title holder.
     */
    @NotNull CompletableFuture<CreateFreeholdResult> registerFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable Party titleHolder);

    /**
     * @deprecated use {@link #registerFreehold(WorldGuardRegion, Double, Party, Party)}. Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    default @NotNull CompletableFuture<CreateFreeholdResult> registerFreehold(
            @NotNull WorldGuardRegion region,
            @Nullable Double price,
            @NotNull Party authority,
            @Nullable UUID titleHolder) {
        return registerFreehold(region, price, authority, titleHolder == null ? null : Party.personal(titleHolder));
    }

    // --- Create/Register Leasehold ---

    sealed interface CreateLeaseholdResult {
        record Success(@NotNull String regionId) implements CreateLeaseholdResult {}
        record AlreadyRegistered(@NotNull String regionId) implements CreateLeaseholdResult {}
        record Error(@NotNull String message) implements CreateLeaseholdResult {}
    }

    @NotNull CompletableFuture<CreateLeaseholdResult> createLeasehold(
            @NotNull WorldGuardRegion region,
            double price, long durationSeconds,
            int maxRenewals, @NotNull Party landlord);

    @NotNull CompletableFuture<CreateLeaseholdResult> registerLeasehold(
            @NotNull WorldGuardRegion region,
            double price, long durationSeconds,
            int maxRenewals, @NotNull Party landlord);

    // --- Subregion QuickCreate ---

    sealed interface QuickCreateSubregionResult {
        record Success(@NotNull String regionId,
                       @NotNull String parentId) implements QuickCreateSubregionResult {}
        record NoFreeholdContract(@NotNull String parentId) implements QuickCreateSubregionResult {}
        record RegionExists(@NotNull String regionId) implements QuickCreateSubregionResult {}
        /** The parent's titleholder is no longer one the caller accepts. */
        record ParentTitleChanged(@NotNull String parentId) implements QuickCreateSubregionResult {}
        record Error(@NotNull String message) implements QuickCreateSubregionResult {}
    }

    /**
     * Creates a subregion for lease inside a freehold.
     *
     * @param landlord who is paid its rent. A player also owns the WorldGuard region; for an account
     *                 or group it has no owner of its own, and inherits its parent's
     * @param titleHolderCheck asked, as the subregion is created, about whoever holds the parent's title,
     *                 {@code null} for nobody; when it refuses them nothing is created. Runs on the
     *                 database executor
     */
    @NotNull CompletableFuture<QuickCreateSubregionResult> quickCreateSubregion(
            @NotNull WorldGuardRegion parentRegion,
            @NotNull String childName,
            @NotNull Region selection,
            double price, long durationSeconds, int maxRenewals,
            @NotNull Party landlord,
            @NotNull Predicate<@Nullable Party> titleHolderCheck);

    /** Creates a subregion for lease inside a freehold, whoever holds the parent's title. */
    default @NotNull CompletableFuture<QuickCreateSubregionResult> quickCreateSubregion(
            @NotNull WorldGuardRegion parentRegion,
            @NotNull String childName,
            @NotNull Region selection,
            double price, long durationSeconds, int maxRenewals,
            @NotNull Party landlord) {
        return quickCreateSubregion(parentRegion, childName, selection, price, durationSeconds, maxRenewals,
                landlord, titleHolder -> true);
    }

    /** {@link #quickCreateSubregion(WorldGuardRegion, String, Region, double, long, int, Party)} for a player. */
    default @NotNull CompletableFuture<QuickCreateSubregionResult> quickCreateSubregion(
            @NotNull WorldGuardRegion parentRegion,
            @NotNull String childName,
            @NotNull Region selection,
            double price, long durationSeconds, int maxRenewals,
            @NotNull UUID landlordId) {
        return quickCreateSubregion(parentRegion, childName, selection, price, durationSeconds, maxRenewals,
                Party.personal(landlordId));
    }

    // --- Sign Place ---

    sealed interface PlaceSignResult {
        record Success(@NotNull String regionId) implements PlaceSignResult {}
        record NotRegistered(@NotNull String regionId) implements PlaceSignResult {}
        record Error(@NotNull String message) implements PlaceSignResult {}
    }

    @NotNull CompletableFuture<PlaceSignResult> placeSign(
            @NotNull WorldGuardRegion region,
            @NotNull UUID signWorldId, int blockX, int blockY, int blockZ);

    // --- Sign Remove ---

    sealed interface RemoveSignResult {
        record Success() implements RemoveSignResult {}
        record NotRegistered() implements RemoveSignResult {}
        record Error(@NotNull String message) implements RemoveSignResult {}
    }

    @NotNull CompletableFuture<RemoveSignResult> removeSign(
            @NotNull UUID signWorldId, int blockX, int blockY, int blockZ);

    // --- Sign List ---

    @NotNull CompletableFuture<List<RealtySignEntity>> listSigns(
            @NotNull String regionId, @NotNull UUID worldId);

    // ═══════════════════════════════════════
    // SIMPLE PROXY OPERATIONS (DB-only)
    // ═══════════════════════════════════════

    // --- Agent ---

    /** @param inviter who invites: the titleholder, or an authorizer of the account or group that is */
    @NotNull CompletableFuture<RealtyBackend.InviteAgentResult> inviteAgent(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext inviter, @NotNull ActorContext invitee, boolean bypassConflict);

    /** {@link #inviteAgent(String, UUID, ActorContext, ActorContext, boolean)} by a player acting for themselves. */
    default @NotNull CompletableFuture<RealtyBackend.InviteAgentResult> inviteAgent(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull UUID inviterId, @NotNull ActorContext invitee, boolean bypassConflict) {
        return inviteAgent(regionId, worldId, ActorContext.player(inviterId, false), invitee, bypassConflict);
    }

    @NotNull CompletableFuture<RealtyBackend.AcceptAgentInviteResult> acceptAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext invitee, boolean bypassConflict);

    @NotNull CompletableFuture<RealtyBackend.WithdrawAgentInviteResult> withdrawAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull UUID inviteeId);

    @NotNull CompletableFuture<RealtyBackend.RejectAgentInviteResult> rejectAgentInvite(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull UUID inviteeId);

    @NotNull CompletableFuture<Integer> removeSanctionedAuctioneer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull UUID auctioneerId, @NotNull UUID actorId);

    // --- Auction ---

    /**
     * Starts an auction with the acting player as the auctioneer. Fires
     * {@link io.github.md5sha256.realty.api.event.AuctionCreateEvent} first, returning
     * {@link RealtyBackend.CreateAuctionResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.AuctionCreatedEvent} once the auction exists.
     */
    @NotNull CompletableFuture<RealtyBackend.CreateAuctionResult> createAuction(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, long biddingDurationSeconds,
            long paymentDurationSeconds, double minBid, double minBidStep);

    /**
     * Cancels the region's auction as the console.
     *
     * @deprecated use {@link #cancelAuction(String, UUID, UUID)}, which names who cancelled
     */
    @Deprecated
    default @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId) {
        return cancelAuction(regionId, worldId, (UUID) null);
    }

    /**
     * Cancels the region's auction if the actor runs the freehold's sales, and refunds its bidders:
     * see {@link RealtyBackend#cancelAuction(String, UUID, ActorContext)}. Fires
     * {@link io.github.md5sha256.realty.api.event.AuctionCancelledEvent} when it was cancelled.
     */
    @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx);

    /**
     * Cancels the region's auction and refunds its bidders, checking nobody's right to. Fires
     * {@link io.github.md5sha256.realty.api.event.AuctionCancelledEvent} when there was one.
     *
     * @param actorId the player who cancelled it, or null for the console or a plugin
     */
    @NotNull CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(
            @NotNull String regionId, @NotNull UUID worldId, @Nullable UUID actorId);

    /**
     * Places a bid. Fires {@link io.github.md5sha256.realty.api.event.AuctionBidEvent} first,
     * returning {@link RealtyBackend.BidResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.AuctionBidPlacedEvent} once the bid stands.
     */
    @NotNull CompletableFuture<RealtyBackend.BidResult> performBid(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party bidder, double bidAmount, boolean bypassConflict);

    /** {@link #performBid(String, UUID, ActorContext, Party, double, boolean)} as the player themself. */
    default @NotNull CompletableFuture<RealtyBackend.BidResult> performBid(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext bidder, double bidAmount, boolean bypassConflict) {
        return performBid(regionId, worldId, bidder, Party.personal(bidder.requirePlayer()), bidAmount, bypassConflict);
    }

    /**
     * Every auction that has not finished, whether still taking bids or waiting for its winner to
     * pay, soonest bidding end first. A plugin can call this on startup to catch up.
     */
    @NotNull CompletableFuture<List<RealtyBackend.ActiveAuction>> listActiveAuctions();

    // --- Offer ---

    /**
     * Every freehold that accepts offers, or has an accepted offer still being paid for, with its
     * open offers. A freehold with an auction running is left out.
     */
    @NotNull CompletableFuture<List<RealtyBackend.OfferListing>> listOfferListings();

    /**
     * Places an offer. Fires {@link io.github.md5sha256.realty.api.event.OfferPlaceEvent} first,
     * returning {@link RealtyBackend.OfferResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.OfferPlacedEvent} once the offer stands.
     */
    @NotNull CompletableFuture<RealtyBackend.OfferResult> placeOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer, double price, boolean bypassConflict);

    /** {@link #placeOffer(String, UUID, ActorContext, Party, double, boolean)} as the player themself. */
    default @NotNull CompletableFuture<RealtyBackend.OfferResult> placeOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext offerer, double price, boolean bypassConflict) {
        return placeOffer(regionId, worldId, offerer, Party.personal(offerer.requirePlayer()), price, bypassConflict);
    }

    /**
     * Accepts an offer as the acting player. Fires
     * {@link io.github.md5sha256.realty.api.event.OfferAcceptEvent} first, returning
     * {@link RealtyBackend.AcceptOfferResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.OfferAcceptedEvent} once it is accepted.
     */
    @NotNull CompletableFuture<RealtyBackend.AcceptOfferResult> acceptOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer);

    /** {@link #acceptOffer(String, UUID, ActorContext, Party)} for a player's offer. */
    default @NotNull CompletableFuture<RealtyBackend.AcceptOfferResult> acceptOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull UUID offererId) {
        return acceptOffer(regionId, worldId, ctx, Party.personal(offererId));
    }

    /** Withdraws {@code offerer}'s offer. Fires {@link io.github.md5sha256.realty.api.event.OfferWithdrawnEvent}. */
    @NotNull CompletableFuture<RealtyBackend.WithdrawOfferResult> withdrawOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer);

    /** {@link #withdrawOffer(String, UUID, ActorContext, Party)} for a player's own offer. */
    default @NotNull CompletableFuture<RealtyBackend.WithdrawOfferResult> withdrawOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull UUID offererId) {
        return withdrawOffer(regionId, worldId, ActorContext.player(offererId, false), Party.personal(offererId));
    }

    /** Rejects one offer. Fires {@link io.github.md5sha256.realty.api.event.OfferRejectedEvent}. */
    @NotNull CompletableFuture<RealtyBackend.RejectOfferResult> rejectOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull Party offerer);

    /** {@link #rejectOffer(String, UUID, ActorContext, Party)} for a player's offer. */
    default @NotNull CompletableFuture<RealtyBackend.RejectOfferResult> rejectOffer(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, @NotNull UUID offererId) {
        return rejectOffer(regionId, worldId, ctx, Party.personal(offererId));
    }

    /** Rejects every open offer. Fires an {@link io.github.md5sha256.realty.api.event.OfferRejectedEvent} for each. */
    @NotNull CompletableFuture<RealtyBackend.RejectAllOffersResult> rejectAllOffers(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx);

    /**
     * Sets whether the freehold accepts offers. Fires
     * {@link io.github.md5sha256.realty.api.event.OffersToggledEvent} when the state changes, and
     * returns {@link RealtyBackend.ToggleOffersResult.NoChange} when it already was that state.
     */
    @NotNull CompletableFuture<RealtyBackend.ToggleOffersResult> toggleOffers(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, boolean accepting);

    /** The open offers made by any of {@code offerers}, newest first. */
    @NotNull CompletableFuture<List<OutboundOfferView>> listOutboundOffers(@NotNull Set<Party> offerers);

    default @NotNull CompletableFuture<List<OutboundOfferView>> listOutboundOffers(@NotNull UUID offererId) {
        return listOutboundOffers(Set.of(Party.personal(offererId)));
    }

    /** The open offers on the regions held by any of {@code titleHolders}, newest first. */
    @NotNull CompletableFuture<List<InboundOfferView>> listInboundOffers(@NotNull Set<Party> titleHolders);

    default @NotNull CompletableFuture<List<InboundOfferView>> listInboundOffers(@NotNull UUID titleHolderId) {
        return listInboundOffers(Set.of(Party.personal(titleHolderId)));
    }

    /** Who has an open offer on the region; empty unless {@code ctx} may answer an offer there. */
    @NotNull CompletableFuture<List<RealtyBackend.Placed>> listOfferers(@NotNull String regionId,
                                                                        @NotNull UUID worldId,
                                                                        @NotNull ActorContext ctx);

    /** Who is buying the region. Tells anyone who asks: show a sender only the parties they act for. */
    @NotNull CompletableFuture<RealtyBackend.Buyers> findBuyers(@NotNull String regionId, @NotNull UUID worldId);

    // --- Sale fees ---

    /**
     * The fees a sale of the freehold to {@code buyer} at {@code price} would carry now. Nothing
     * is saved. {@link FeeQuote#none(double)} when the region has no freehold.
     */
    @NotNull CompletableFuture<FeeQuote> previewFees(@NotNull WorldGuardRegion region,
                                                     @NotNull Party buyer,
                                                     double price);

    /** {@link #previewFees(WorldGuardRegion, Party, double)} for a player. */
    default @NotNull CompletableFuture<FeeQuote> previewFees(@NotNull WorldGuardRegion region,
                                                             @NotNull UUID buyerId,
                                                             double price) {
        return previewFees(region, Party.personal(buyerId), price);
    }

    /**
     * Sets the actor's fee on the freehold, or with {@code asAuthority} the authority's. Fires
     * {@link io.github.md5sha256.realty.api.event.FeeChangeEvent} first, returning
     * {@link RealtyBackend.SetFeeResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.FeeChangedEvent} once the fee stands. See
     * {@link RealtyBackend#setFee}.
     */
    @NotNull CompletableFuture<RealtyBackend.SetFeeResult> setFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx,
            double percent, @NotNull FeeSide side, boolean asAuthority);

    /**
     * Removes the actor's fee, or with {@code asAuthority} the authority's. Fires
     * {@link io.github.md5sha256.realty.api.event.FeeRemovedEvent}.
     */
    @NotNull CompletableFuture<RealtyBackend.RemoveFeeResult> removeFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, boolean asAuthority);

    /**
     * The seller approves the seller-paid fee paid to {@code recipient}. Fires
     * {@link io.github.md5sha256.realty.api.event.FeeApprovedEvent}.
     */
    @NotNull CompletableFuture<RealtyBackend.ResolveFeeResult> approveFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull Party recipient);

    /**
     * The seller refuses the seller-paid fee paid to {@code recipient}. Fires
     * {@link io.github.md5sha256.realty.api.event.FeeRejectedEvent}.
     */
    @NotNull CompletableFuture<RealtyBackend.ResolveFeeResult> rejectFee(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull Party recipient);

    /** The fees on the freehold. See {@link RealtyBackend#listFees}. */
    @NotNull CompletableFuture<List<RealtyBackend.FeeListing>> listFees(@NotNull WorldGuardRegion region);

    /**
     * Chooses the levy for one freehold. Fires
     * {@link io.github.md5sha256.realty.api.event.LevyChangeEvent} first, returning
     * {@link RealtyBackend.SetLevyResult.Cancelled} if a listener cancels it, and
     * {@link io.github.md5sha256.realty.api.event.LevyChangedEvent} once the choice stands.
     */
    @NotNull CompletableFuture<RealtyBackend.SetLevyResult> setRegionLevy(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx, @NotNull String levyName);

    /** Clears one freehold's levy choice. Fires the same events as {@link #setRegionLevy}. */
    @NotNull CompletableFuture<RealtyBackend.SetLevyResult> clearRegionLevy(
            @NotNull WorldGuardRegion region, @NotNull ActorContext ctx);

    /** Chooses the levy for every freehold of {@code authority}. Fires the same events as {@link #setRegionLevy}. */
    @NotNull CompletableFuture<RealtyBackend.SetLevyResult> setAuthorityLevy(
            @NotNull Party authority, @NotNull ActorContext ctx, @NotNull String levyName);

    /** Clears the authority's levy choice. Fires the same events as {@link #setRegionLevy}. */
    @NotNull CompletableFuture<RealtyBackend.SetLevyResult> clearAuthorityLevy(
            @NotNull Party authority, @NotNull ActorContext ctx);

    /** Every levy the server defines. */
    @NotNull CompletableFuture<List<LevyDefinition>> listLevies();

    // --- Property Config ---

    @NotNull CompletableFuture<RealtyBackend.SetAuthorityResult> setAuthority(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull Party authority);

    /**
     * Sets the price as the console does: no check of who is acting and no tenancy condition.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     */
    default @NotNull CompletableFuture<RealtyBackend.SetPriceResult> setPrice(
            @NotNull String regionId, @NotNull UUID worldId, double price) {
        return setPrice(regionId, worldId, price, ActorContext.console(), false);
    }

    /**
     * Sets the price of a freehold or a leasehold.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     *
     * @param ctx        who is acting; they must manage the region's holder unless they bypass
     *                   the check
     * @param vacantOnly whether a lease that has a tenant refuses the change, even for a
     *                   bypassing actor
     */
    @NotNull CompletableFuture<RealtyBackend.SetPriceResult> setPrice(
            @NotNull String regionId, @NotNull UUID worldId, double price,
            @NotNull ActorContext ctx, boolean vacantOnly);

    /**
     * Clears the price as the console does: no check of who is acting.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     */
    default @NotNull CompletableFuture<RealtyBackend.UnsetPriceResult> unsetPrice(
            @NotNull String regionId, @NotNull UUID worldId) {
        return unsetPrice(regionId, worldId, ActorContext.console());
    }

    /**
     * Clears a freehold's price.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     *
     * @param ctx who is acting; they must manage the freehold's holder unless they bypass the check
     */
    @NotNull CompletableFuture<RealtyBackend.UnsetPriceResult> unsetPrice(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx);

    /**
     * Sets the duration as the console does: no check of who is acting and no tenancy condition.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     */
    default @NotNull CompletableFuture<RealtyBackend.SetDurationResult> setDuration(
            @NotNull String regionId, @NotNull UUID worldId, long durationSeconds) {
        return setDuration(regionId, worldId, durationSeconds, ActorContext.console(), false);
    }

    /**
     * Sets a leasehold's duration.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     *
     * @param ctx        who is acting; they must manage the landlord unless they bypass the check
     * @param vacantOnly whether a lease that has a tenant refuses the change, even for a
     *                   bypassing actor
     */
    @NotNull CompletableFuture<RealtyBackend.SetDurationResult> setDuration(
            @NotNull String regionId, @NotNull UUID worldId, long durationSeconds,
            @NotNull ActorContext ctx, boolean vacantOnly);

    /**
     * Sets the renewal limit as the console does: no check of who is acting and no tenancy condition.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     */
    default @NotNull CompletableFuture<RealtyBackend.SetMaxRenewalsResult> setMaxRenewals(
            @NotNull String regionId, @NotNull UUID worldId, int maxRenewals) {
        return setMaxRenewals(regionId, worldId, maxRenewals, ActorContext.console(), false);
    }

    /**
     * Sets a leasehold's renewal limit.
     *
     * <p>The returned future completes on the main thread, so it must not be joined from there.
     *
     * @param ctx        who is acting; they must manage the landlord unless they bypass the check
     * @param vacantOnly whether a lease that has a tenant refuses the change, even for a
     *                   bypassing actor
     */
    @NotNull CompletableFuture<RealtyBackend.SetMaxRenewalsResult> setMaxRenewals(
            @NotNull String regionId, @NotNull UUID worldId, int maxRenewals,
            @NotNull ActorContext ctx, boolean vacantOnly);

    @NotNull CompletableFuture<RealtyBackend.SetRentableResult> setRentable(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx, boolean accepting);

    // --- Group mapping ---

    /** Refused while money is on its way to or from the group, unless its present account is closed. */
    @NotNull CompletableFuture<RealtyBackend.MapGroupResult> mapGroup(
            @NotNull String groupName, @NotNull Party.Account account);

    @NotNull CompletableFuture<RealtyBackend.UnmapGroupResult> unmapGroup(@NotNull String groupName);

    @NotNull CompletableFuture<List<GroupMapping>> listGroupMappings();

    // --- Leasehold Modifications ---

    @NotNull CompletableFuture<RealtyBackend.ProposeModificationResult> proposeModification(
            @NotNull String regionId, @NotNull UUID worldId,
            @NotNull ActorContext ctx,
            @Nullable Double newPrice, @Nullable Long newDurationSeconds, @Nullable Integer newMaxExtensions);

    default @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> acceptModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx) {
        return acceptModification(regionId, worldId, ctx, null);
    }

    /**
     * Accepts the tenant's pending proposal unless it sets more extensions than
     * {@code extensionCap}; see {@link RealtyBackend#acceptModification(String, UUID, ActorContext, Integer)}.
     */
    @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> acceptModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx,
            @Nullable Integer extensionCap);

    @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> rejectModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx);

    @NotNull CompletableFuture<RealtyBackend.ResolveModificationResult> withdrawModification(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx);

    @NotNull CompletableFuture<RealtyBackend.CancelTerminationResult> cancelTermination(
            @NotNull String regionId, @NotNull UUID worldId, @NotNull ActorContext ctx);

    /** Tenant proposals awaiting any of the given landlords, such as every party a player manages. */
    @NotNull CompletableFuture<List<LeaseholdModificationView>> listModificationsAwaitingLandlord(
            @NotNull Set<Party> landlords);

    @NotNull CompletableFuture<List<LeaseholdModificationView>> listPendingModificationsByProposer(
            @NotNull UUID proposerId);

    // --- Query ---

    @NotNull CompletableFuture<RealtyBackend.RegionInfo> getRegionInfo(
            @NotNull String regionId, @NotNull UUID worldId);

    @NotNull CompletableFuture<@Nullable FreeholdContractEntity> getFreeholdContract(
            @NotNull String regionId, @NotNull UUID worldId);

    @NotNull CompletableFuture<@Nullable LeaseholdContractEntity> getLeaseholdContract(
            @NotNull String regionId, @NotNull UUID worldId);

    /** See {@link RealtyBackend#listRegions(Party, int, int)}. */
    @NotNull CompletableFuture<RealtyBackend.ListResult> listRegions(
            @NotNull Party target, int limit, int offset);

    default @NotNull CompletableFuture<RealtyBackend.ListResult> listRegions(
            @NotNull UUID targetId, int limit, int offset) {
        return listRegions(Party.personal(targetId), limit, offset);
    }

    @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listOwnedRegions(
            @NotNull Party target, int limit, int offset);

    default @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listOwnedRegions(
            @NotNull UUID targetId, int limit, int offset) {
        return listOwnedRegions(Party.personal(targetId), limit, offset);
    }

    /** See {@link RealtyBackend#listAuthorityRegions(Party, int, int)}. */
    @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listAuthorityRegions(
            @NotNull Party target, int limit, int offset);

    default @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listAuthorityRegions(
            @NotNull UUID targetId, int limit, int offset) {
        return listAuthorityRegions(Party.personal(targetId), limit, offset);
    }

    /** See {@link RealtyBackend#listLandlordRegions(Party, int, int)}. */
    @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listLandlordRegions(
            @NotNull Party target, int limit, int offset);

    default @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listLandlordRegions(
            @NotNull UUID targetId, int limit, int offset) {
        return listLandlordRegions(Party.personal(targetId), limit, offset);
    }

    @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listRentedRegions(
            @NotNull Party target, int limit, int offset);

    default @NotNull CompletableFuture<RealtyBackend.SingleCategoryResult> listRentedRegions(
            @NotNull UUID targetId, int limit, int offset) {
        return listRentedRegions(Party.personal(targetId), limit, offset);
    }

    @NotNull CompletableFuture<RealtyBackend.HistoryResult> searchHistory(
            @NotNull String regionId, @NotNull UUID worldId,
            @Nullable String eventType, @Nullable LocalDateTime since,
            @Nullable UUID playerId, int limit, int offset);

    @NotNull CompletableFuture<RealtyBackend.RegionWithState> getRegionWithState(
            @NotNull String regionId, @NotNull UUID worldId);

    @NotNull CompletableFuture<@NotNull Map<String, String>> getRegionPlaceholders(
            @NotNull String regionId, @NotNull UUID worldId);

    // --- Region Tags ---

    /**
     * The tags on any region with this name, whatever world it is in.
     *
     * @deprecated a name is unique only within a world; use {@link #getTagIdsByRegion(String, UUID)}
     */
    @Deprecated
    @NotNull CompletableFuture<@NotNull List<String>> getTagIdsByRegion(@NotNull String worldGuardRegionId);

    /** The tags on the region with this name in this world. */
    @NotNull CompletableFuture<@NotNull List<String>> getTagIdsByRegion(@NotNull String worldGuardRegionId,
                                                                        @NotNull UUID worldId);

    @NotNull CompletableFuture<@NotNull List<String>> getRegionIdsByTag(@NotNull String tagId);

    @NotNull CompletableFuture<Integer> countRegionsByTag(@NotNull String tagId);
}
