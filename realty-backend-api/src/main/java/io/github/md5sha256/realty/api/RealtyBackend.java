package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.entity.FreeholdContractAuctionEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.database.entity.HistoryEntry;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdModificationView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.StatisticsEntity;
import io.github.md5sha256.realty.database.entity.TagCountEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

public interface RealtyBackend {

    // --- Sanctioned Auctioneers ---

    int removeSanctionedAuctioneer(@NotNull String worldGuardRegionId,
                                   @NotNull UUID worldId,
                                   @NotNull UUID auctioneerId,
                                   @NotNull UUID actorId);

    // --- Agent Invites ---

    sealed interface InviteAgentResult {
        record Success() implements InviteAgentResult {}
        record NoFreeholdContract() implements InviteAgentResult {}
        record NotTitleHolder() implements InviteAgentResult {}
        /** The invitee is the titleholder, or acts for the account or group that is. */
        record IsTitleHolder() implements InviteAgentResult {}
        record IsAuthority() implements InviteAgentResult {}
        record AlreadyAgent() implements InviteAgentResult {}
        record AlreadyInvited() implements InviteAgentResult {}
    }

    /**
     * Invites a player to act as the freehold's agent. The invitee must not deal with its authority:
     * see {@link #executeBuy} for the conflict-of-interest rule, which answers
     * {@link InviteAgentResult.IsAuthority}. The invitee's groups may be unknown here, because the
     * permission plugin cannot tell the groups of a player who is offline, so
     * {@link #acceptAgentInvite} applies the rule again.
     *
     * @param inviter        who invites; they must be the titleholder, or an authorizer of the account
     *                       or group that is. Anyone else is answered {@link InviteAgentResult.NotTitleHolder}
     * @param invitee        the invited player and the parties they act for
     * @param bypassConflict whether the invitee holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull InviteAgentResult inviteAgent(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull ActorContext inviter,
                                           @NotNull ActorContext invitee,
                                           boolean bypassConflict);

    /** {@link #inviteAgent(String, UUID, ActorContext, ActorContext, boolean)} by a player acting for themselves. */
    default @NotNull InviteAgentResult inviteAgent(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   @NotNull UUID inviterId,
                                                   @NotNull ActorContext invitee,
                                                   boolean bypassConflict) {
        return inviteAgent(worldGuardRegionId, worldId, ActorContext.player(inviterId, false), invitee,
                bypassConflict);
    }

    sealed interface AcceptAgentInviteResult {
        record Success(@NotNull UUID inviterId) implements AcceptAgentInviteResult {}
        record NotFound() implements AcceptAgentInviteResult {}
        record AlreadyAgent() implements AcceptAgentInviteResult {}
        /** The invitee is the titleholder, or by now acts for it; the invite stays pending. */
        record IsTitleHolder() implements AcceptAgentInviteResult {}
        /** The invitee may not deal with the freehold's authority; the invite stays pending. */
        record IsAuthority() implements AcceptAgentInviteResult {}
    }

    /**
     * Accepts an invite, applying the conflict-of-interest rule of {@link #executeBuy} again with
     * what is known of the invitee now.
     *
     * @param invitee        the invited player and the parties they act for
     * @param bypassConflict whether the invitee holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull AcceptAgentInviteResult acceptAgentInvite(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId,
                                                       @NotNull ActorContext invitee,
                                                       boolean bypassConflict);

    sealed interface WithdrawAgentInviteResult {
        record Success() implements WithdrawAgentInviteResult {}
        record NotFound() implements WithdrawAgentInviteResult {}
    }

    @NotNull WithdrawAgentInviteResult withdrawAgentInvite(@NotNull String worldGuardRegionId,
                                                           @NotNull UUID worldId,
                                                           @NotNull UUID inviteeId);

    sealed interface RejectAgentInviteResult {
        record Success(@NotNull UUID inviterId) implements RejectAgentInviteResult {}
        record NotFound() implements RejectAgentInviteResult {}
    }

    @NotNull RejectAgentInviteResult rejectAgentInvite(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId,
                                                       @NotNull UUID inviteeId);

    // --- Auction ---

    sealed interface CreateAuctionResult {
        record Success() implements CreateAuctionResult {}
        record NotSanctioned() implements CreateAuctionResult {}
        record NoFreeholdContract() implements CreateAuctionResult {}
        /** The region already has at least one offer; offers and auctions are mutually exclusive. */
        record OffersExist() implements CreateAuctionResult {}
        /** A listener cancelled the {@code AuctionCreateEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements CreateAuctionResult {}
    }

    /**
     * Starts an auction with the acting player as the auctioneer. The actor must manage the freehold's
     * authority, hold its title, or be a sanctioned auctioneer; the admin bypass plays no part.
     */
    @NotNull CreateAuctionResult createAuction(@NotNull String worldGuardRegionId,
                                               @NotNull UUID worldId,
                                               @NotNull ActorContext ctx,
                                               long biddingDurationSeconds,
                                               long paymentDurationSeconds,
                                               double minBid,
                                               double minBidStep);

    /** A party that bid or made an offer, and the player who did it for them. */
    record Placed(@NotNull Party party, @NotNull UUID placedBy) {}

    /**
     * @param deleted       0 when there was no auction, or when {@code notAuthorized}
     * @param bidders       every party that bid, each with who placed its highest bid
     * @param notAuthorized whether there is an auction that the actor may not cancel
     */
    record CancelAuctionResult(int deleted, @NotNull List<Placed> bidders, boolean notAuthorized) {}

    /**
     * Cancels the region's auction if the actor runs the freehold's sales: they manage its
     * titleholder or its authority, are its sanctioned agent, or bypass the check.
     */
    @NotNull CancelAuctionResult cancelAuction(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                                               @NotNull ActorContext ctx);

    /** Cancels the region's auction, checking nobody's right to. */
    default @NotNull CancelAuctionResult cancelAuction(@NotNull String worldGuardRegionId, @NotNull UUID worldId) {
        return cancelAuction(worldGuardRegionId, worldId, ActorContext.console());
    }

    /**
     * An auction that has not finished: still taking bids, or waiting for its winner to pay.
     *
     * @param highestBid      while bidding, the standing bid, or null when nobody has bid; while
     *                        paying, the bid being paid for, which after a missed payment is the
     *                        runner-up's
     * @param biddingEndsAt   when bidding ends unless someone bids; null once the winner is paying
     * @param paymentDeadline when the winner must have paid by; null while bidding
     * @param amountPaid      how much the winner has paid so far; 0 while bidding
     * @param fees            the fees locked when the winner began paying; null while bidding, and for
     *                        a payment begun before sale fees
     */
    record ActiveAuction(@NotNull String regionId,
                         @NotNull UUID worldId,
                         @NotNull FreeholdContractAuctionEntity auction,
                         @NotNull Phase phase,
                         @Nullable FreeholdContractBid highestBid,
                         @Nullable Instant biddingEndsAt,
                         @Nullable Instant paymentDeadline,
                         double amountPaid,
                         @Nullable FeeQuote fees) {

        public enum Phase {
            BIDDING,
            AWAITING_PAYMENT
        }
    }

    /** Every auction that has not finished, soonest bidding end first. */
    @NotNull List<ActiveAuction> listActiveAuctions();

    // --- Bid ---

    sealed interface BidResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements BidResult {}
        record Success(@Nullable Placed previousBidder) implements BidResult {}
        record NoAuction() implements BidResult {}
        record IsOwner() implements BidResult {}
        record BidTooLowMinimum(double minBid) implements BidResult {}
        record BidTooLowCurrent(double currentHighest) implements BidResult {}
        record AlreadyHighestBidder() implements BidResult {}
        /** The bidding window has passed: the auction waits to be settled and takes no more bids. */
        record BiddingClosed() implements BidResult {}
        /** A listener cancelled the {@code AuctionBidEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements BidResult {}
    }

    /**
     * Places a bid. A bidder who may not deal with the freehold's authority (see {@link #executeBuy}),
     * its titleholder and its auctioneer are refused with {@link BidResult.IsOwner}.
     *
     * @param ctx            the player bidding; its admin bypass plays no part
     * @param bidder         whose money is bid, which the player must be allowed to spend
     * @param bypassConflict whether the player holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull BidResult performBid(@NotNull String worldGuardRegionId,
                                  @NotNull UUID worldId,
                                  @NotNull ActorContext ctx,
                                  @NotNull Party bidder,
                                  double bidAmount,
                                  boolean bypassConflict);

    /** {@link #performBid(String, UUID, ActorContext, Party, double, boolean)} as the player themself. */
    default @NotNull BidResult performBid(@NotNull String worldGuardRegionId,
                                          @NotNull UUID worldId,
                                          @NotNull ActorContext bidder,
                                          double bidAmount,
                                          boolean bypassConflict) {
        return performBid(worldGuardRegionId, worldId, bidder, Party.personal(bidder.requirePlayer()), bidAmount,
                bypassConflict);
    }

    // --- Set Price ---

    sealed interface SetPriceResult {
        record Success() implements SetPriceResult {}
        record NoContract() implements SetPriceResult {}
        record AuctionExists() implements SetPriceResult {}
        record OfferPaymentInProgress() implements SetPriceResult {}
        record BidPaymentInProgress() implements SetPriceResult {}
        record NotAuthorized() implements SetPriceResult {}
        record Occupied() implements SetPriceResult {}
        record UpdateFailed() implements SetPriceResult {}
    }

    /**
     * Sets the price of a freehold or a leasehold, with no check of who is acting and no
     * tenancy condition.
     */
    default @NotNull SetPriceResult setPrice(@NotNull String worldGuardRegionId,
                                             @NotNull UUID worldId,
                                             double price) {
        return setPrice(worldGuardRegionId, worldId, price, ActorContext.console(), false);
    }

    /**
     * Sets the price of a freehold or a leasehold. Only a manager of the holder (the lease's
     * landlord, the freehold's title holder, or its authority while it has no title holder) may,
     * and the write is refused if the holder changes between the check and the write.
     *
     * @param ctx        who is acting; a bypassing actor is not held to the holder check
     * @param vacantOnly whether a leased region with a tenant refuses the change ({@code Occupied});
     *                   a freehold ignores it
     */
    @NotNull SetPriceResult setPrice(@NotNull String worldGuardRegionId,
                                     @NotNull UUID worldId,
                                     double price,
                                     @NotNull ActorContext ctx,
                                     boolean vacantOnly);

    // --- Unset Price ---

    sealed interface UnsetPriceResult {
        record Success() implements UnsetPriceResult {}
        record NoFreeholdContract() implements UnsetPriceResult {}
        record OfferPaymentInProgress() implements UnsetPriceResult {}
        record BidPaymentInProgress() implements UnsetPriceResult {}
        record NotAuthorized() implements UnsetPriceResult {}
        record UpdateFailed() implements UnsetPriceResult {}
    }

    /** Unsets a freehold's price with no check of who is acting. */
    default @NotNull UnsetPriceResult unsetPrice(@NotNull String worldGuardRegionId,
                                                 @NotNull UUID worldId) {
        return unsetPrice(worldGuardRegionId, worldId, ActorContext.console());
    }

    /**
     * Unsets a freehold's price. Only a manager of the title holder (or of the authority while
     * there is no title holder) may, and the write is refused if the holder changes between the
     * check and the write.
     *
     * @param ctx who is acting; a bypassing actor is not held to the holder check
     */
    @NotNull UnsetPriceResult unsetPrice(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @NotNull ActorContext ctx);

    // --- Set Duration ---

    sealed interface SetDurationResult {
        record Success() implements SetDurationResult {}
        record NoLeaseholdContract() implements SetDurationResult {}
        record NotAuthorized() implements SetDurationResult {}
        record Occupied() implements SetDurationResult {}
        record UpdateFailed() implements SetDurationResult {}
    }

    /** Sets a leasehold's duration with no check of who is acting and no tenancy condition. */
    default @NotNull SetDurationResult setDuration(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   long durationSeconds) {
        return setDuration(worldGuardRegionId, worldId, durationSeconds, ActorContext.console(), false);
    }

    /**
     * Sets a leasehold's duration. Only a manager of the landlord may, and the write is refused
     * if the landlord changes between the check and the write.
     *
     * @param ctx        who is acting; a bypassing actor is not held to the landlord check
     * @param vacantOnly whether a lease with a tenant refuses the change ({@code Occupied})
     */
    @NotNull SetDurationResult setDuration(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           long durationSeconds,
                                           @NotNull ActorContext ctx,
                                           boolean vacantOnly);

    // --- Set Max Renewals ---

    sealed interface SetMaxRenewalsResult {
        record Success() implements SetMaxRenewalsResult {}
        record NoLeaseholdContract() implements SetMaxRenewalsResult {}
        record BelowCurrentExtensions(int currentExtensions) implements SetMaxRenewalsResult {}
        record NotAuthorized() implements SetMaxRenewalsResult {}
        record Occupied() implements SetMaxRenewalsResult {}
        record UpdateFailed() implements SetMaxRenewalsResult {}
    }

    /** Sets a leasehold's renewal limit with no check of who is acting and no tenancy condition. */
    default @NotNull SetMaxRenewalsResult setMaxRenewals(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId,
                                                         int maxRenewals) {
        return setMaxRenewals(worldGuardRegionId, worldId, maxRenewals, ActorContext.console(), false);
    }

    /**
     * Sets a leasehold's renewal limit. Only a manager of the landlord may, and the write is
     * refused if the landlord changes between the check and the write.
     *
     * @param ctx        who is acting; a bypassing actor is not held to the landlord check
     * @param vacantOnly whether a lease with a tenant refuses the change ({@code Occupied})
     */
    @NotNull SetMaxRenewalsResult setMaxRenewals(@NotNull String worldGuardRegionId,
                                                 @NotNull UUID worldId,
                                                 int maxRenewals,
                                                 @NotNull ActorContext ctx,
                                                 boolean vacantOnly);

    // --- Set Landlord ---

    sealed interface SetLandlordResult {
        record Success(@NotNull Party previousLandlord) implements SetLandlordResult {}
        record NoLeaseholdContract() implements SetLandlordResult {}
        record UpdateFailed() implements SetLandlordResult {}
        /** The lease has a tenant and the change was asked for only while it has none. */
        record Occupied() implements SetLandlordResult {}
        /** The actor may not hand the current landlord's role to another party. */
        record NotAllowedToReassign(@NotNull Party current) implements SetLandlordResult {}
        /** The actor does not manage the party the role would go to. */
        record NotAllowedToAssign(@NotNull Party requested) implements SetLandlordResult {}
        /** The landlord would not change: the new landlord is already the landlord. */
        record NoChange() implements SetLandlordResult {}
    }

    /**
     * Hands the lease's landlord role to {@code newLandlord}. Unless {@code ctx} bypasses the rules,
     * the current landlord must be in {@link ActorContext#reassigns()} and the new one in
     * {@link ActorContext#manages()}, checked in that order. There is no tenancy condition.
     */
    default @NotNull SetLandlordResult setLandlord(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   @NotNull Party newLandlord,
                                                   @NotNull ActorContext ctx) {
        return setLandlord(worldGuardRegionId, worldId, newLandlord, ctx, false);
    }

    /**
     * Hands the lease's landlord role to {@code newLandlord}. The authority checks are those of
     * {@link #setLandlord(String, UUID, Party, ActorContext)}. The write is also refused with
     * {@link SetLandlordResult.NotAllowedToReassign} (carrying the landlord now stored) if the
     * landlord changes between the check and the write, unless {@code ctx} bypasses the rules.
     *
     * @param ctx        who is acting
     * @param vacantOnly whether a lease with a tenant refuses the change ({@code Occupied})
     */
    @NotNull SetLandlordResult setLandlord(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull Party newLandlord,
                                           @NotNull ActorContext ctx,
                                           boolean vacantOnly);

    // --- Set Authority ---

    sealed interface SetAuthorityResult {
        record Success(@NotNull Party previousAuthority) implements SetAuthorityResult {}
        record NoFreeholdContract() implements SetAuthorityResult {}
        record UpdateFailed() implements SetAuthorityResult {}
    }

    @NotNull SetAuthorityResult setAuthority(@NotNull String worldGuardRegionId,
                                              @NotNull UUID worldId,
                                              @NotNull Party authority);

    // --- Set Title Holder ---

    sealed interface SetTitleHolderResult {
        record Success(@Nullable Party previousTitleHolder) implements SetTitleHolderResult {}
        record NoFreeholdContract() implements SetTitleHolderResult {}
        record UpdateFailed() implements SetTitleHolderResult {}
        record NotAuthorized() implements SetTitleHolderResult {}
        /**
         * The holder would not change: the new holder already holds the title, or
         * {@code setTitleHolder} was asked to clear a title nobody holds.
         */
        record NoChange() implements SetTitleHolderResult {}
        /**
         * A buyer is paying for the region, through a won auction or an accepted offer. Its
         * proceeds are locked to the current seller, so the title may not change hands until
         * that sale finishes or falls through.
         */
        record SaleInPayment() implements SetTitleHolderResult {}
    }

    /** Sets the title holder with no check of who is acting. */
    default @NotNull SetTitleHolderResult setTitleHolder(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId,
                                                         @Nullable Party titleHolder) {
        return setTitleHolder(worldGuardRegionId, worldId, titleHolder, ActorContext.console());
    }

    /** {@link #setTitleHolder(String, UUID, Party)} for a player. */
    default @NotNull SetTitleHolderResult setTitleHolder(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId,
                                                         @Nullable UUID titleHolderId) {
        return setTitleHolder(worldGuardRegionId, worldId, personalOrNull(titleHolderId));
    }

    /**
     * Sets or clears a freehold's title holder. Only a manager of the current holder (the title
     * holder, or the authority while there is none) may, and the write is refused if the holder
     * changes between the check and the write.
     *
     * @param ctx who is acting; a bypassing actor is not held to the holder check
     */
    @NotNull SetTitleHolderResult setTitleHolder(@NotNull String worldGuardRegionId,
                                                 @NotNull UUID worldId,
                                                 @Nullable Party titleHolder,
                                                 @NotNull ActorContext ctx);

    /** {@link #setTitleHolder(String, UUID, Party, ActorContext)} for a player. */
    default @NotNull SetTitleHolderResult setTitleHolder(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId,
                                                         @Nullable UUID titleHolderId,
                                                         @NotNull ActorContext ctx) {
        return setTitleHolder(worldGuardRegionId, worldId, personalOrNull(titleHolderId), ctx);
    }

    private static @Nullable Party personalOrNull(@Nullable UUID playerId) {
        return playerId == null ? null : Party.personal(playerId);
    }

    // --- Transfer Title Holder (sets title holder and clears price) ---

    /**
     * Gives the title away and clears the price. The actor must be the titleholder, or an authorizer of
     * the account or group that is; while there is none, a manager of the authority. They must also
     * manage the new titleholder when it is an account or group. Otherwise
     * {@link SetTitleHolderResult.NotAuthorized} is returned.
     */
    @NotNull SetTitleHolderResult transferTitleHolder(@NotNull String worldGuardRegionId,
                                                      @NotNull UUID worldId,
                                                      @Nullable Party titleHolder,
                                                      @NotNull ActorContext ctx);

    /** Gives the title away and clears the price, checking nobody's right to. */
    default @NotNull SetTitleHolderResult transferTitleHolder(@NotNull String worldGuardRegionId,
                                                              @NotNull UUID worldId,
                                                              @Nullable Party titleHolder) {
        return transferTitleHolder(worldGuardRegionId, worldId, titleHolder, ActorContext.console());
    }

    /** {@link #transferTitleHolder(String, UUID, Party)} for a player. */
    default @NotNull SetTitleHolderResult transferTitleHolder(@NotNull String worldGuardRegionId,
                                                              @NotNull UUID worldId,
                                                              @Nullable UUID titleHolderId) {
        return transferTitleHolder(worldGuardRegionId, worldId, personalOrNull(titleHolderId));
    }

    // --- Update Subregion Landlords ---

    void updateSubregionLandlords(@NotNull List<String> childRegionIds,
                                  @NotNull UUID worldId,
                                  @NotNull Party newLandlord);

    // --- Set Tenant ---

    sealed interface SetTenantResult {
        record Success(@Nullable UUID previousTenant, @NotNull Party landlord) implements SetTenantResult {}
        record NoLeaseholdContract() implements SetTenantResult {}
        record UpdateFailed() implements SetTenantResult {}
        record NotAuthorized() implements SetTenantResult {}
        record Occupied() implements SetTenantResult {}
        /** The tenant would not change: the new tenant is already the tenant, or there is no tenant to clear. */
        record NoChange() implements SetTenantResult {}
    }

    /** Sets the tenant with no check of who is acting and no tenancy condition. */
    default @NotNull SetTenantResult setTenant(@NotNull String worldGuardRegionId,
                                               @NotNull UUID worldId,
                                               @Nullable UUID tenantId) {
        return setTenant(worldGuardRegionId, worldId, tenantId, ActorContext.console(), false);
    }

    /**
     * Sets or clears a lease's tenant. Only a manager of the landlord may, and the write is
     * refused if the landlord changes between the check and the write.
     *
     * @param ctx        who is acting; a bypassing actor is not held to the landlord check
     * @param vacantOnly whether a lease with a tenant refuses the change ({@code Occupied})
     */
    @NotNull SetTenantResult setTenant(@NotNull String worldGuardRegionId,
                                       @NotNull UUID worldId,
                                       @Nullable UUID tenantId,
                                       @NotNull ActorContext ctx,
                                       boolean vacantOnly);

    // --- Buy (fixed-price) ---

    sealed interface BuyResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements BuyResult {}
        /**
         * @param undo what {@link #rollbackBuy} needs to put the region back as it was
         * @param fees the fees on the sale, worked out under the reservation; nothing is saved
         *             for them until {@link #recordBuyFees} runs
         */
        record Success(double price, @NotNull Party authority, @Nullable Party titleHolder,
                       @NotNull BuyUndo undo, @NotNull FeeQuote fees) implements BuyResult {}
        record NoFreeholdContract() implements BuyResult {}
        record NotForFreehold() implements BuyResult {}
        record IsAuthority() implements BuyResult {}
        record IsTitleHolder() implements BuyResult {}
        record UpdateFailed() implements BuyResult {}
    }

    /**
     * What a reservation took away, kept so that it can be put back.
     *
     * @param historyId   the record of the sale
     * @param offers      the offers that were on the region
     * @param auctioneers everybody who was sanctioned to auction it
     */
    record BuyUndo(int historyId,
                   @NotNull List<WithdrawnOffer> offers,
                   @NotNull List<UUID> auctioneers) {}

    /** An offer as it stood when a reservation withdrew it. */
    record WithdrawnOffer(@NotNull Party offerer, @NotNull UUID placedBy, double offerPrice, @NotNull LocalDateTime offerTime) {}

    /**
     * Reserves the region for the buyer, ahead of payment. In one transaction: the title
     * passes to them, the asking price is cleared so that nobody else can buy it in the
     * meantime, the offers and sanctioned auctioneers the sale overtakes are withdrawn,
     * and the sale is recorded.
     *
     * <p>If the payment then fails, {@link #rollbackBuy} undoes every part of that.</p>
     *
     * <p>A region with an accepted offer or a winning bid that is being paid for is not
     * for sale, and this answers {@link BuyResult.NotForFreehold}. Selling it would take
     * the region from under somebody who has already paid part of its price.</p>
     *
     * <p>Conflict of interest: a buyer who is the authority itself is refused with
     * {@link BuyResult.IsAuthority}, whatever their permissions. A buyer who manages the
     * authority is refused too, unless {@code bypassConflict} is set. Bids, offers and agent
     * invites follow the same rule.</p>
     *
     * @param ctx            the player buying; its admin bypass plays no part
     * @param buyer          who pays and receives the title, whose money the player must be allowed to spend
     * @param bypassConflict whether the player holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull BuyResult executeBuy(@NotNull String worldGuardRegionId,
                                  @NotNull UUID worldId,
                                  @NotNull ActorContext ctx,
                                  @NotNull Party buyer,
                                  boolean bypassConflict);

    /** {@link #executeBuy(String, UUID, ActorContext, Party, boolean)} as the player themself. */
    default @NotNull BuyResult executeBuy(@NotNull String worldGuardRegionId,
                                          @NotNull UUID worldId,
                                          @NotNull ActorContext buyer,
                                          boolean bypassConflict) {
        return executeBuy(worldGuardRegionId, worldId, buyer, Party.personal(buyer.requirePlayer()), bypassConflict);
    }

    /**
     * Undoes a reservation made by {@link #executeBuy} that was not paid for. The region
     * is left as it was found: the title, the asking price, the offers and the
     * sanctioned auctioneers are put back, and the record of the sale is removed.
     *
     * <p>The region is put back only if the buyer still holds the title. If somebody
     * else has changed it since, the reservation is already gone, and putting the old
     * holder back would undo their change and not the buyer's. The record of the sale
     * is removed either way: the buyer did not buy the region.</p>
     */
    void rollbackBuy(@NotNull String worldGuardRegionId,
                     @NotNull UUID worldId,
                     @NotNull Party buyer,
                     @NotNull BuyResult.Success reserved);

    /**
     * Records the fees of a buy whose money has moved: one line per fee and one for the seller's
     * proceeds, all already paid. In the same transaction the change of titleholder clears the
     * fees it leaves without their basis: the region's agent fees and the previous titleholder's.
     *
     * @param placedBy the player who bought for {@code buyer}
     * @param seller who sold the region: its previous titleholder, or its authority
     * @param quote  the fees {@link BuyResult.Success#fees()} reported
     */
    void recordBuyFees(@NotNull String worldGuardRegionId,
                       @NotNull UUID worldId,
                       @NotNull Party buyer,
                       @NotNull UUID placedBy,
                       @NotNull Party seller,
                       @NotNull FeeQuote quote);

    /**
     * The fees a sale of the freehold to {@code buyer} at {@code price} would carry now, worked
     * out as a sale would lock them. While an auction runs, its auctioneer is the agent running the
     * sale, so their agent fee applies; otherwise no agent runs it. Nothing is saved.
     *
     * @return the quote, or {@link FeeQuote#none(double)} when the region has no freehold
     */
    @NotNull FeeQuote previewFees(@NotNull String worldGuardRegionId,
                                  @NotNull UUID worldId,
                                  @NotNull Party buyer,
                                  double price);

    /** {@link #previewFees(String, UUID, Party, double)} for a player. */
    default @NotNull FeeQuote previewFees(@NotNull String worldGuardRegionId,
                                          @NotNull UUID worldId,
                                          @NotNull UUID buyerId,
                                          double price) {
        return previewFees(worldGuardRegionId, worldId, Party.personal(buyerId), price);
    }

    // --- Create Freehold ---

    boolean createFreehold(@NotNull String worldGuardRegionId,
                           @NotNull UUID worldId,
                           @Nullable Double price,
                           @NotNull Party authority,
                           @Nullable Party titleHolder);

    /** {@link #createFreehold(String, UUID, Double, Party, Party)} for a player. */
    default boolean createFreehold(@NotNull String worldGuardRegionId,
                                   @NotNull UUID worldId,
                                   @Nullable Double price,
                                   @NotNull Party authority,
                                   @Nullable UUID titleHolderId) {
        return createFreehold(worldGuardRegionId, worldId, price, authority, personalOrNull(titleHolderId));
    }

    // --- Create Leasehold ---

    boolean createLeasehold(@NotNull String worldGuardRegionId,
                            @NotNull UUID worldId,
                            double price,
                            long durationSeconds,
                            int maxRenewals,
                            @NotNull Party landlord);

    // --- Rent ---

    sealed interface RentResult {
        /**
         * @param historyId the record of the letting, for {@link #rollbackRent} to remove
         */
        record Success(double price, long durationSeconds, @NotNull Party landlord,
                       int historyId) implements RentResult {}
        record NoLeaseholdContract() implements RentResult {}
        record AlreadyOccupied() implements RentResult {}
        record NotAcceptingTenants() implements RentResult {}
        record UpdateFailed() implements RentResult {}
    }

    /**
     * Lets the region to the tenant, ahead of payment, and records the letting. If the
     * payment then fails, {@link #rollbackRent} undoes both.
     */
    @NotNull RentResult rentRegion(@NotNull String worldGuardRegionId,
                                   @NotNull UUID worldId,
                                   @NotNull UUID tenantId);

    // --- Set Rentable (accepting new tenants) ---

    sealed interface SetRentableResult {
        record Success(boolean acceptingTenants) implements SetRentableResult {}
        record NoLeaseholdContract() implements SetRentableResult {}
        record NotAuthorized() implements SetRentableResult {}
        record NoChange(boolean acceptingTenants) implements SetRentableResult {}
        record UpdateFailed() implements SetRentableResult {}
    }

    /** Sets whether a leasehold accepts new tenants. Only a manager of the landlord, or an admin, may. */
    @NotNull SetRentableResult setRentable(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull ActorContext ctx,
                                           boolean accepting);

    /**
     * Undoes a letting made by {@link #rentRegion} that was not paid for: the region has
     * no tenant again, and the record of the letting is removed.
     *
     * <p>The tenant is cleared only if it is still this tenant. The record is removed
     * either way: this tenant did not rent the region.</p>
     */
    void rollbackRent(@NotNull String worldGuardRegionId,
                      @NotNull UUID worldId,
                      @NotNull UUID tenantId,
                      @NotNull RentResult.Success reserved);

    // --- Unrent ---

    sealed interface UnrentResult {
        /**
         * @param previous  the tenancy as it stood before it was ended
         * @param historyId the record of its ending
         */
        record Success(double refund, @NotNull UUID tenantId, @NotNull Party landlord,
                       @NotNull Tenancy previous, int historyId) implements UnrentResult {}
        record NoLeaseholdContract() implements UnrentResult {}
        /** The lease is scheduled for termination; it can only end via the sweep on the effective date. */
        record Terminating() implements UnrentResult {}
        record UpdateFailed() implements UnrentResult {}
    }

    /**
     * The dates of a tenancy and how many of its extensions have been used.
     *
     * @param extensionsUsed null on a lease with no cap on extensions
     */
    record Tenancy(@Nullable LocalDateTime startDate,
                   @Nullable LocalDateTime endDate,
                   @Nullable Integer extensionsUsed) {}

    /**
     * Ends the tenancy, ahead of the refund, and records its ending. If the refund then
     * cannot be paid, {@link #rollbackUnrent} undoes both.
     */
    @NotNull UnrentResult unrentRegion(@NotNull String worldGuardRegionId,
                                       @NotNull UUID worldId,
                                       @NotNull UUID tenantId);

    /**
     * Undoes an ending made by {@link #unrentRegion} whose refund could not be paid. The
     * tenancy is put back as it was, with the same dates and the same extensions used,
     * and the record of its ending is removed.
     *
     * <p>Does nothing if the region has a tenant already. Somebody has moved in since,
     * so this tenancy did end, and the record of that is left.</p>
     */
    void rollbackUnrent(@NotNull String worldGuardRegionId,
                        @NotNull UUID worldId,
                        @NotNull UUID tenantId,
                        @NotNull UnrentResult.Success ended);

    // --- Renew Leasehold ---

    sealed interface RenewLeaseholdResult {
        /**
         * @param undo what {@link #rollbackRenewLeasehold} needs to put the lease back
         */
        record Success(double price, @NotNull Party landlord,
                       @NotNull RenewUndo undo) implements RenewLeaseholdResult {}
        record NoLeaseholdContract() implements RenewLeaseholdResult {}
        record NoExtensionsRemaining() implements RenewLeaseholdResult {}
        /** The lease is scheduled for termination and can no longer be extended. */
        record Terminating() implements RenewLeaseholdResult {}
        record UpdateFailed() implements RenewLeaseholdResult {}
    }

    /**
     * What a renewal changed, kept so that it can be put back.
     *
     * @param historyId    the record of the renewal
     * @param appliedTerms the change of terms that fell due with it, or null if none did
     */
    record RenewUndo(int historyId, @Nullable AppliedTerms appliedTerms) {}

    /**
     * A change of terms that was applied, and the terms it replaced.
     *
     * @param modificationId the change that was applied
     * @param historyId      the record of its being applied
     */
    record AppliedTerms(int modificationId,
                        int historyId,
                        double previousPrice,
                        long previousDurationSeconds,
                        @Nullable Integer previousMaxExtensions,
                        @Nullable Integer previousExtensionsUsed) {}

    /**
     * Extends the lease by one period, ahead of payment, and records the renewal. A
     * landlord's change of terms that falls due with it is applied first, so that the
     * renewal is charged on the new terms.
     *
     * <p>If the payment then fails, {@link #rollbackRenewLeasehold} undoes all of it.</p>
     */
    @NotNull RenewLeaseholdResult renewLeasehold(@NotNull String worldGuardRegionId,
                                                 @NotNull UUID worldId,
                                                 @NotNull UUID tenantId);

    /**
     * Undoes a renewal made by {@link #renewLeasehold} that was not paid for. The lease
     * ends when it did before and the extension is not used up. A change of terms that
     * was applied with the renewal is taken back and left pending, to fall due with the
     * next renewal that is paid for. The records of both are removed.
     *
     * <p>The lease is put back only if this tenant still holds it. The record of the
     * renewal is removed either way.</p>
     */
    void rollbackRenewLeasehold(@NotNull String worldGuardRegionId,
                                @NotNull UUID worldId,
                                @NotNull UUID tenantId,
                                @NotNull RenewLeaseholdResult.Success reserved);

    // --- Leasehold Modifications (pending term changes) ---

    sealed interface ProposeModificationResult {
        /** {@code active} is {@code true} for a landlord proposal (applies on next renewal), false when awaiting the landlord. */
        record Success(int modificationId, @NotNull String proposerRole, boolean active,
                       @NotNull Party landlord, @NotNull UUID tenantId) implements ProposeModificationResult {}
        record NoLeaseholdContract() implements ProposeModificationResult {}
        record NotOccupied() implements ProposeModificationResult {}
        record Terminating() implements ProposeModificationResult {}
        record NotAuthorized() implements ProposeModificationResult {}
        record UpdateFailed() implements ProposeModificationResult {}
    }

    /**
     * Proposes a change to a leasehold's terms ({@code null} fields are left unchanged and merge with any
     * existing same-role proposal). The proposer's role is derived from {@code ctx}: the tenant first,
     * then a manager of the landlord (or an admin), who acts as the landlord. The landlord's proposal
     * becomes {@code ACTIVE} (applies on the tenant's next renewal); the tenant's becomes
     * {@code AWAITING_LANDLORD}.
     */
    @NotNull ProposeModificationResult proposeModification(@NotNull String worldGuardRegionId,
                                                           @NotNull UUID worldId,
                                                           @NotNull ActorContext ctx,
                                                           @Nullable Double newPrice,
                                                           @Nullable Long newDurationSeconds,
                                                           @Nullable Integer newMaxExtensions);

    sealed interface ResolveModificationResult {
        /** {@code tenantId} is the lease's tenant, or {@code null} when the lease has none. */
        record Success(int modificationId, @Nullable UUID tenantId, @NotNull Party landlord,
                       @NotNull String proposerRole) implements ResolveModificationResult {}
        record NoLeaseholdContract() implements ResolveModificationResult {}
        record NoPendingProposal() implements ResolveModificationResult {}
        /** The pending modification is not a tenant proposal awaiting the landlord (accept/reject only). */
        record NotTenantProposal() implements ResolveModificationResult {}
        /**
         * The caller does not manage the landlord (accept/reject, and withdrawing a landlord proposal)
         * or is not the proposer of a tenant proposal (withdraw).
         */
        record NotAuthorized() implements ResolveModificationResult {}
        record UpdateFailed() implements ResolveModificationResult {}
        /**
         * The proposal sets {@code proposed} extensions, but the accepting player may grant at most
         * {@code cap} (accept only). The proposal stays pending.
         */
        record AboveExtensionCap(int cap, int proposed) implements ResolveModificationResult {}
    }

    /** A manager of the landlord (or an admin) accepts a tenant's pending proposal, promoting it to {@code ACTIVE}. */
    default @NotNull ResolveModificationResult acceptModification(@NotNull String worldGuardRegionId,
                                                                  @NotNull UUID worldId,
                                                                  @NotNull ActorContext ctx) {
        return acceptModification(worldGuardRegionId, worldId, ctx, null);
    }

    /**
     * As {@link #acceptModification(String, UUID, ActorContext)}, but refuses with
     * {@link ResolveModificationResult.AboveExtensionCap} when the pending proposal sets more
     * extensions than {@code extensionCap}, leaving it pending. A {@code null} cap means no cap.
     */
    @NotNull ResolveModificationResult acceptModification(@NotNull String worldGuardRegionId,
                                                          @NotNull UUID worldId,
                                                          @NotNull ActorContext ctx,
                                                          @Nullable Integer extensionCap);

    /** A manager of the landlord (or an admin) rejects a tenant's pending proposal. */
    @NotNull ResolveModificationResult rejectModification(@NotNull String worldGuardRegionId,
                                                          @NotNull UUID worldId,
                                                          @NotNull ActorContext ctx);

    /**
     * Withdraws the pending proposal. Any manager of the landlord (or an admin) may withdraw a landlord
     * proposal; only the proposer (or an admin) may withdraw a tenant proposal.
     */
    @NotNull ResolveModificationResult withdrawModification(@NotNull String worldGuardRegionId,
                                                            @NotNull UUID worldId,
                                                            @NotNull ActorContext ctx);

    /**
     * Tenant proposals awaiting a decision from any of the given landlords (inbox). A player's
     * inbox passes every party the player manages, so that a proposal on a lease of an account
     * reaches everyone who acts for the account.
     */
    @NotNull List<LeaseholdModificationView> listModificationsAwaitingLandlord(@NotNull Set<Party> landlords);

    /** The given player's own non-terminal proposals (outbox). */
    @NotNull List<LeaseholdModificationView> listPendingModificationsByProposer(@NotNull UUID proposerId);

    // --- Terminate Leasehold (with notice) ---

    sealed interface TerminateLeaseholdResult {
        record Success(@NotNull UUID tenantId, @NotNull Party landlord) implements TerminateLeaseholdResult {}
        record NoLeaseholdContract() implements TerminateLeaseholdResult {}
        record NotOccupied() implements TerminateLeaseholdResult {}
        record AlreadyTerminating() implements TerminateLeaseholdResult {}
        record UpdateFailed() implements TerminateLeaseholdResult {}
    }

    /**
     * Schedules an early termination. {@code newEndDate} (already &ge; {@code effectiveDate}) becomes the
     * paid-through end so the regular expiry never fires first; the lease actually ends at
     * {@code effectiveDate}. The caller (Paper layer) is responsible for charging any forced extensions
     * before invoking this, under the per-region lock.
     */
    @NotNull TerminateLeaseholdResult terminateLease(@NotNull String worldGuardRegionId,
                                                     @NotNull UUID worldId,
                                                     @NotNull LocalDateTime newEndDate,
                                                     @NotNull LocalDateTime effectiveDate,
                                                     @NotNull String terminatedByRole);

    sealed interface CancelTerminationResult {
        /**
         * {@code tenantId} is the lease's tenant, or {@code null} for a lease that has none.
         * {@code deleteMarkRemoved} is whether the lease was marked for deletion: cancelling the
         * termination removes the mark and opens the lease to tenants again.
         */
        record Success(@NotNull String terminatedByRole, @NotNull Party landlord,
                       @Nullable UUID tenantId, boolean deleteMarkRemoved) implements CancelTerminationResult {}
        record NoLeaseholdContract() implements CancelTerminationResult {}
        record NotTerminating() implements CancelTerminationResult {}
        /** The caller did not initiate the termination (and is not an admin). */
        record NotAuthorized() implements CancelTerminationResult {}
        record UpdateFailed() implements CancelTerminationResult {}
    }

    /**
     * Cancels a scheduled termination. Only the side that started it may: any manager of the landlord,
     * or the tenant. An admin may always.
     */
    @NotNull CancelTerminationResult cancelTermination(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId,
                                                       @NotNull ActorContext ctx);

    // --- Delete ---

    sealed interface DeleteLeaseholdResult {
        record Success() implements DeleteLeaseholdResult {}
        record NoLeaseholdContract() implements DeleteLeaseholdResult {}
        record NotAuthorized() implements DeleteLeaseholdResult {}
        /** The lease has {@code tenantId}; {@code terminationEffectiveDate} is set while it is being terminated. */
        record Occupied(@NotNull UUID tenantId, @Nullable LocalDateTime terminationEffectiveDate)
                implements DeleteLeaseholdResult {}
    }

    /**
     * Deletes a leasehold region while it has no tenant. Only a manager of the landlord may, unless
     * the actor bypasses; a tenant always refuses it. The landlord and vacancy conditions are part of
     * the delete itself, so a rent or landlord change committing meanwhile makes it delete nothing.
     */
    @NotNull DeleteLeaseholdResult deleteVacantLeasehold(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId,
                                                         @NotNull ActorContext ctx);

    // --- Rename ---

    sealed interface RenameRegionResult {
        /** {@code tenantId} is the tenant of the region's lease, if it is rented. */
        record Success(@NotNull Optional<UUID> tenantId) implements RenameRegionResult {}
        record NoRegion() implements RenameRegionResult {}
        /** A region in the same world already has the new name. */
        record NameTaken() implements RenameRegionResult {}
        record NotAuthorized() implements RenameRegionResult {}
    }

    /**
     * Renames any registered region and moves its history and tags to the new name. Everything
     * else follows by the region's id. Only an actor who bypasses may; a landlord renames a
     * subregion with {@link #renameSubregion}. Records of past sales keep the name the region had.
     *
     * <p>Tags and history are keyed by name and survive a region delete. Tags left under the new
     * name by a deleted region are removed. History left under it stays and is from then on shown
     * as the renamed region's; renaming back moves that history to the old name too.</p>
     */
    @NotNull RenameRegionResult renameRegion(@NotNull String worldGuardRegionId,
                                             @NotNull String newWorldGuardRegionId,
                                             @NotNull UUID worldId,
                                             @NotNull ActorContext ctx);

    /**
     * Renames a subregion as {@link #renameRegion} does. A subregion is a leasehold whose
     * WorldGuard parent is a registered freehold; the caller reads the parent from WorldGuard and
     * passes its name. The actor must manage the lease's landlord, unless they bypass. Both
     * conditions, the landlord and the parent being a registered freehold, are part of the rename
     * itself, so a change committing meanwhile makes it rename nothing.
     */
    @NotNull RenameRegionResult renameSubregion(@NotNull String worldGuardRegionId,
                                                @NotNull String newWorldGuardRegionId,
                                                @NotNull UUID worldId,
                                                @NotNull String parentWorldGuardRegionId,
                                                @NotNull ActorContext ctx);

    sealed interface MarkDeletionResult {
        /** Marked; the region is deleted once the termination taking effect at {@code effectiveDate} ends it. */
        record Success(@NotNull LocalDateTime effectiveDate) implements MarkDeletionResult {}
        record NoLeaseholdContract() implements MarkDeletionResult {}
        record NotAuthorized() implements MarkDeletionResult {}
        /** Only a lease being terminated can be marked: the termination is what ends the tenancy. */
        record NotTerminating() implements MarkDeletionResult {}
        record AlreadyMarked(@NotNull LocalDateTime effectiveDate) implements MarkDeletionResult {}
        /** The lease changed between the check and the write; the caller may try again. */
        record UpdateFailed() implements MarkDeletionResult {}
    }

    /**
     * Marks a terminating lease to be deleted once it has no tenant, and closes it to new tenants.
     * Only a manager of the landlord may, unless the actor bypasses.
     */
    @NotNull MarkDeletionResult markForDeletion(@NotNull String worldGuardRegionId,
                                                @NotNull UUID worldId,
                                                @NotNull ActorContext ctx);

    sealed interface UnmarkDeletionResult {
        record Success() implements UnmarkDeletionResult {}
        record NoLeaseholdContract() implements UnmarkDeletionResult {}
        record NotAuthorized() implements UnmarkDeletionResult {}
        record NotMarked() implements UnmarkDeletionResult {}
        /** The lease changed between the check and the write; the caller may try again. */
        record UpdateFailed() implements UnmarkDeletionResult {}
    }

    /**
     * Removes a lease's deletion mark and opens it to tenants again. Any termination stands.
     * Only a manager of the landlord may, unless the actor bypasses.
     */
    @NotNull UnmarkDeletionResult unmarkForDeletion(@NotNull String worldGuardRegionId,
                                                    @NotNull UUID worldId,
                                                    @NotNull ActorContext ctx);

    /** A region the sweep deleted because its lease was marked and had no tenant. */
    record DeletedLeasehold(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                            @NotNull Party landlord) {}

    /** Deletes every marked lease that has no tenant, each with its region, and lists them. */
    @NotNull List<DeletedLeasehold> deleteMarkedVacantLeaseholds();

    int deleteRegion(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    // --- Info ---

    record RegionInfo(
            @Nullable FreeholdContractEntity freehold,
            @Nullable LeaseholdContractEntity leasehold,
            @Nullable FreeholdContractAuctionEntity auction,
            @Nullable Double lastSoldPrice,
            @Nullable FreeholdContractBid highestBid
    ) {}

    @Nullable FreeholdContractEntity getFreeholdContract(@NotNull String worldGuardRegionId,
                                                         @NotNull UUID worldId);

    @Nullable LeaseholdContractEntity getLeaseholdContract(@NotNull String worldGuardRegionId,
                                                           @NotNull UUID worldId);

    /** Every party in the Party table that is not a player: each account and each group. */
    @NotNull List<Party> listNonPlayerParties();

    /**
     * The group's mapped party, or {@code null} if {@code /realty group map} has not created
     * one for it yet. The lookup is case-insensitive.
     */
    @Nullable Party.Group findGroupParty(@NotNull String groupName);

    /** The account party stored for this account id, or null when no contract has ever named it. */
    @Nullable Party.Account findAccountParty(int accountId);

    // --- Group mapping ---

    sealed interface MapGroupResult {
        record Created(@NotNull Party.Group group) implements MapGroupResult {}
        record Changed(@NotNull Party.Group previous, @NotNull Party.Group current) implements MapGroupResult {}
        record NoChange(@NotNull Party.Group group) implements MapGroupResult {}
        /** Money is on its way to or from the group: see {@link #mapGroup(String, Party.Account, boolean)}. */
        record MoneyMoving(@NotNull Party.Group group, int count) implements MapGroupResult {}
    }

    /**
     * Gives a permission group an account, which makes the group a party. A group that already
     * has one is changed in place: its party id stays, so every contract that names the group
     * keeps naming it and pays or is paid through the new account from now on. The name is
     * stored in lower case.
     *
     * <p>Refused while money is on its way: while the group is paying for a bid or an offer, or is
     * owed a refund or a line of a sale. The rest would go to or come from the new account, and a
     * refund would reach an account that never paid.</p>
     *
     * @param accountClosed whether the group's present account can no longer pay or be paid. Such
     *                      money is stuck until the group has another account, so it does not refuse
     */
    @NotNull MapGroupResult mapGroup(@NotNull String groupName, @NotNull Party.Account account, boolean accountClosed);

    default @NotNull MapGroupResult mapGroup(@NotNull String groupName, @NotNull Party.Account account) {
        return mapGroup(groupName, account, false);
    }

    sealed interface UnmapGroupResult {
        record Success(@NotNull Party.Group group) implements UnmapGroupResult {}
        record NotMapped() implements UnmapGroupResult {}
        record StillInUse(int contractCount, int historyCount) implements UnmapGroupResult {}
    }

    /**
     * Removes a group's account, and with it the group's party. Refused while any contract or
     * history entry names the group, since those rows point at the party.
     */
    @NotNull UnmapGroupResult unmapGroup(@NotNull String groupName);

    /** Every group that has an account, ordered by group name. */
    @NotNull List<GroupMapping> listGroupMappings();

    @NotNull RegionInfo getRegionInfo(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    @Nullable RegionState getRegionState(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    @NotNull Map<String, String> getRegionPlaceholders(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId);

    record RegionWithState(
            @NotNull RealtyRegionEntity region,
            @NotNull RegionState state,
            @NotNull Map<String, String> placeholders
    ) {}

    @NotNull List<RegionWithState> getAllRegionsWithState();

    @Nullable RegionWithState getRegionWithState(@NotNull String worldGuardRegionId,
                                                 @NotNull UUID worldId);

    /**
     * Whether the region is registered with Realty at all, independent of any
     * contract on it.
     *
     * <p>This is not {@link #getRegionState}: that returns {@code null} both for an
     * unregistered region and for a registered one carrying no contract, so it cannot
     * answer this question.</p>
     */
    boolean isRegistered(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    // --- Authority Check ---

    /**
     * Whether the actor holds the freehold's title, rents the leasehold, or manages its landlord.
     * The freehold's authority does not count, and neither does the admin bypass.
     */
    boolean checkRegionAuthority(@NotNull String worldGuardRegionId,
                                 @NotNull UUID worldId,
                                 @NotNull ActorContext ctx);

    // --- List ---

    record ListResult(
            int ownedCount,
            int authorityCount,
            int landlordCount,
            int rentedCount,
            @NotNull List<RealtyRegionEntity> owned,
            @NotNull List<RealtyRegionEntity> authority,
            @NotNull List<RealtyRegionEntity> landlord,
            @NotNull List<RealtyRegionEntity> rented
    ) {
        public int totalCount() {
            return ownedCount + authorityCount + landlordCount + rentedCount;
        }
    }

    /**
     * The regions whose title {@code target} holds ({@code owned}), whose freehold authority it is
     * ({@code authority}), which it lets as the landlord of a lease ({@code landlord}) and which it
     * rents ({@code rented}), paged across the four in that order. Only a player holds a title or
     * rents, so for any other party those two are empty.
     */
    @NotNull ListResult listRegions(@NotNull Party target, int limit, int offset);

    default @NotNull ListResult listRegions(@NotNull UUID targetId, int limit, int offset) {
        return listRegions(Party.personal(targetId), limit, offset);
    }

    record SingleCategoryResult(
            int totalCount,
            @NotNull List<RealtyRegionEntity> regions
    ) {}

    /** The regions whose title {@code target} holds; none for a party that is not a player. */
    @NotNull SingleCategoryResult listOwnedRegions(@NotNull Party target, int limit, int offset);

    default @NotNull SingleCategoryResult listOwnedRegions(@NotNull UUID targetId, int limit, int offset) {
        return listOwnedRegions(Party.personal(targetId), limit, offset);
    }

    /** The freeholds whose authority {@code target} is. */
    @NotNull SingleCategoryResult listAuthorityRegions(@NotNull Party target, int limit, int offset);

    default @NotNull SingleCategoryResult listAuthorityRegions(@NotNull UUID targetId, int limit, int offset) {
        return listAuthorityRegions(Party.personal(targetId), limit, offset);
    }

    /** The leaseholds {@code target} lets as their landlord, whether a tenant rents them or not. */
    @NotNull SingleCategoryResult listLandlordRegions(@NotNull Party target, int limit, int offset);

    default @NotNull SingleCategoryResult listLandlordRegions(@NotNull UUID targetId, int limit, int offset) {
        return listLandlordRegions(Party.personal(targetId), limit, offset);
    }

    /** The regions {@code target} rents; none for a party that is not a player. */
    @NotNull SingleCategoryResult listRentedRegions(@NotNull Party target, int limit, int offset);

    default @NotNull SingleCategoryResult listRentedRegions(@NotNull UUID targetId, int limit, int offset) {
        return listRentedRegions(Party.personal(targetId), limit, offset);
    }

    // --- Offers ---

    /** The open offers made by any of {@code offerers}, newest first. */
    @NotNull List<OutboundOfferView> listOutboundOffers(@NotNull Set<Party> offerers);

    default @NotNull List<OutboundOfferView> listOutboundOffers(@NotNull UUID offererId) {
        return listOutboundOffers(Set.of(Party.personal(offererId)));
    }

    /** The open offers on the regions held by any of {@code titleHolders}, newest first. */
    @NotNull List<InboundOfferView> listInboundOffers(@NotNull Set<Party> titleHolders);

    default @NotNull List<InboundOfferView> listInboundOffers(@NotNull UUID titleHolderId) {
        return listInboundOffers(Set.of(Party.personal(titleHolderId)));
    }

    /**
     * Who has an open offer on the region, for someone who may answer one. Offers are private, so
     * the list is empty for anyone else.
     */
    @NotNull List<Placed> listOfferers(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                                       @NotNull ActorContext ctx);

    /**
     * Who is buying the region.
     *
     * @param bidPayer        whose won bid is being paid, or {@code null}
     * @param offerPayer      whose accepted offer is being paid, or {@code null}
     * @param pendingOfferers whose offers are not yet answered
     */
    record Buyers(@Nullable Party bidPayer, @Nullable Party offerPayer, @NotNull List<Party> pendingOfferers) {
    }

    /** Tells anyone who asks: show a sender only the parties they act for. */
    @NotNull Buyers findBuyers(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    sealed interface WithdrawOfferResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements WithdrawOfferResult {}
        record Success(@Nullable Party titleHolder) implements WithdrawOfferResult {}
        record NoOffer() implements WithdrawOfferResult {}
        record OfferAccepted() implements WithdrawOfferResult {}
    }

    /** Takes back the offer made by {@code offerer}, whose money the actor must be allowed to spend. */
    @NotNull WithdrawOfferResult withdrawOffer(@NotNull String worldGuardRegionId,
                                               @NotNull UUID worldId,
                                               @NotNull ActorContext ctx,
                                               @NotNull Party offerer);

    /** {@link #withdrawOffer(String, UUID, ActorContext, Party)} for a player's own offer. */
    default @NotNull WithdrawOfferResult withdrawOffer(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId,
                                                       @NotNull UUID offererId) {
        return withdrawOffer(worldGuardRegionId, worldId, ActorContext.player(offererId, false),
                Party.personal(offererId));
    }

    sealed interface RejectOfferResult {
        record Success(@NotNull Placed offerer) implements RejectOfferResult {}
        record NotSanctioned() implements RejectOfferResult {}
        record NoOffer() implements RejectOfferResult {}
        record OfferAccepted() implements RejectOfferResult {}
    }

    @NotNull RejectOfferResult rejectOffer(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull ActorContext ctx,
                                           @NotNull Party offerer);

    /** {@link #rejectOffer(String, UUID, ActorContext, Party)} for a player's offer. */
    default @NotNull RejectOfferResult rejectOffer(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   @NotNull ActorContext ctx,
                                                   @NotNull UUID offererId) {
        return rejectOffer(worldGuardRegionId, worldId, ctx, Party.personal(offererId));
    }

    sealed interface RejectAllOffersResult {
        record Success(@NotNull List<Placed> offerers) implements RejectAllOffersResult {}
        record NotSanctioned() implements RejectAllOffersResult {}
        record NoFreeholdContract() implements RejectAllOffersResult {}
        record OfferAccepted() implements RejectAllOffersResult {}
    }

    @NotNull RejectAllOffersResult rejectAllOffers(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   @NotNull ActorContext ctx);

    sealed interface OfferResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements OfferResult {}
        record Success(@Nullable Party titleHolder) implements OfferResult {}
        record NoFreeholdContract() implements OfferResult {}
        record NotAcceptingOffers() implements OfferResult {}
        record IsOwner() implements OfferResult {}
        record AlreadyHasOffer() implements OfferResult {}
        record AuctionExists() implements OfferResult {}
        record InsertFailed() implements OfferResult {}
        /** A listener cancelled the {@code OfferPlaceEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements OfferResult {}
    }

    /**
     * Places an offer. An offerer who may not deal with the freehold's authority (see
     * {@link #executeBuy}) and its titleholder are refused with {@link OfferResult.IsOwner}.
     *
     * @param ctx            the player making the offer; its admin bypass plays no part
     * @param offerer        whose money is offered, which the player must be allowed to spend
     * @param bypassConflict whether the player holds {@code realty.bypass.conflict-of-interest}
     */
    @NotNull OfferResult placeOffer(@NotNull String worldGuardRegionId,
                                    @NotNull UUID worldId,
                                    @NotNull ActorContext ctx,
                                    @NotNull Party offerer,
                                    double price,
                                    boolean bypassConflict);

    /** {@link #placeOffer(String, UUID, ActorContext, Party, double, boolean)} as the player themself. */
    default @NotNull OfferResult placeOffer(@NotNull String worldGuardRegionId,
                                            @NotNull UUID worldId,
                                            @NotNull ActorContext offerer,
                                            double price,
                                            boolean bypassConflict) {
        return placeOffer(worldGuardRegionId, worldId, offerer, Party.personal(offerer.requirePlayer()), price,
                bypassConflict);
    }

    sealed interface ToggleOffersResult {
        record Success(boolean acceptingOffers) implements ToggleOffersResult {}
        record NotSanctioned() implements ToggleOffersResult {}
        record NoFreeholdContract() implements ToggleOffersResult {}
        record UpdateFailed() implements ToggleOffersResult {}
        /** The freehold already was in the requested state. */
        record NoChange() implements ToggleOffersResult {}
    }

    /** Like the other offer actions, and an admin may too. */
    /**
     * A freehold that accepts offers, or has an accepted offer still being paid for.
     *
     * @param price  the listed price, or null when none is set
     * @param offers its open offers, oldest first, each with its payment once accepted
     * @param fees   the fees locked when an offer was accepted; null until then, and for a payment
     *               begun before sale fees
     */
    record OfferListing(@NotNull String regionId,
                        @NotNull UUID worldId,
                        @NotNull Party authority,
                        @Nullable Party titleHolder,
                        @Nullable Double price,
                        @NotNull List<InboundOfferView> offers,
                        @Nullable FeeQuote fees) {}

    /** Every freehold that accepts offers or is being paid for through one, by region id. */
    @NotNull List<OfferListing> listOfferListings();

    @NotNull ToggleOffersResult toggleOffers(@NotNull String worldGuardRegionId,
                                             @NotNull UUID worldId,
                                             @NotNull ActorContext ctx,
                                             boolean acceptingOffers);

    sealed interface AcceptOfferResult {
        /**
         * @param placedBy        the player who made the offer
         * @param price           the offer's price
         * @param totalDue        what the offerer now owes: the price plus the buyer's fees, as locked
         * @param paymentDeadline when the offerer must have paid by
         */
        record Success(@NotNull UUID placedBy, double price, double totalDue,
                       @NotNull LocalDateTime paymentDeadline) implements AcceptOfferResult {}
        record NotSanctioned() implements AcceptOfferResult {}
        record NoOffer() implements AcceptOfferResult {}
        record AuctionExists() implements AcceptOfferResult {}
        record AlreadyAccepted() implements AcceptOfferResult {}
        record InsertFailed() implements AcceptOfferResult {}
        /** No holding account is configured, so the offerer's instalments would have nowhere to wait. */
        record NoHoldingAccount() implements AcceptOfferResult {}
        /** A listener cancelled the {@code OfferAcceptEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements AcceptOfferResult {}
    }

    /**
     * The actor must manage the freehold's authority, hold its title, or be a sanctioned auctioneer;
     * the admin bypass plays no part. The same holds for {@link #rejectOffer} and {@link #rejectAllOffers}.
     */
    @NotNull AcceptOfferResult acceptOffer(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull ActorContext ctx,
                                           @NotNull Party offerer);

    /** {@link #acceptOffer(String, UUID, ActorContext, Party)} for a player's offer. */
    default @NotNull AcceptOfferResult acceptOffer(@NotNull String worldGuardRegionId,
                                                   @NotNull UUID worldId,
                                                   @NotNull ActorContext ctx,
                                                   @NotNull UUID offererId) {
        return acceptOffer(worldGuardRegionId, worldId, ctx, Party.personal(offererId));
    }

    // --- Pay Offer ---

    /**
     * Payments are counted against the payment's total due: the price plus any buyer-paid fees.
     * {@code oldRules} marks a payment begun before sale fees, which pays the seller directly.
     * Amounts are rounded to cents, half up, and compared in whole cents.
     */
    sealed interface PayOfferResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements PayOfferResult {}
        record Success(double newTotal, double remaining,
                       @NotNull Party authority, @Nullable Party titleHolder,
                       boolean oldRules) implements PayOfferResult {}
        /**
         * @param fees    the fees locked for the sale; {@link FeeQuote#none(double)} under the old rules
         * @param saleRef the {@code offerId} the fee lines are kept under
         */
        record FullyPaid(@NotNull Party authority, @Nullable Party titleHolder,
                         @NotNull FeeQuote fees, boolean oldRules, int saleRef) implements PayOfferResult {}
        record NoPaymentRecord() implements PayOfferResult {}
        record PaymentExpired() implements PayOfferResult {}
        record ExceedsAmountOwed(double amountOwed) implements PayOfferResult {}
        /** An earlier instalment is still pending: its money has not been confirmed as moved. */
        record PaymentInProgress() implements PayOfferResult {}
        /** The amount is zero or less once rounded to cents. Nothing was recorded. */
        record InvalidAmount() implements PayOfferResult {}
    }

    /**
     * Counts an instalment towards {@code offerer}'s accepted offer. Any player allowed to spend
     * the offerer's money may pay, not only the one who made the offer.
     */
    @NotNull PayOfferResult payOffer(@NotNull String worldGuardRegionId,
                                     @NotNull UUID worldId,
                                     @NotNull ActorContext ctx,
                                     @NotNull Party offerer,
                                     double amount);

    /** {@link #payOffer(String, UUID, ActorContext, Party, double)} for a player's own offer. */
    default @NotNull PayOfferResult payOffer(@NotNull String worldGuardRegionId,
                                             @NotNull UUID worldId,
                                             @NotNull UUID offererId,
                                             double amount) {
        return payOffer(worldGuardRegionId, worldId, ActorContext.player(offererId, false),
                Party.personal(offererId), amount);
    }

    /**
     * Confirms an instalment {@link #payOffer} counted as pending, once its money has moved into
     * the holding account (or, under the old rules, to the seller). Only confirmed money counts
     * towards a refund or a finalize.
     *
     * @param paidBy   the player who paid the instalment for {@code offerer}, kept on a refund
     * @param oldRules whether the payment follows the old rules, as {@link #payOffer} reported: its
     *                 instalment went to the seller, not the holding account. The caller passes it
     *                 because the payment may be gone by now.
     * @return {@code false} when the payment is gone, as when the region was deleted while the money
     *         moved; under the new rules the amount is then recorded as a refund owed to the buyer,
     *         under the old rules it is only logged, because the holding account never received it
     */
    boolean confirmPayOffer(@NotNull String worldGuardRegionId, @NotNull UUID worldId, @NotNull Party offerer,
                            @NotNull UUID paidBy, double amount, boolean oldRules);

    /** Drops an instalment {@link #payOffer} counted as pending whose money did not move. */
    void rollbackPayOffer(@NotNull String worldGuardRegionId,
                          @NotNull UUID worldId,
                          @NotNull Party offerer,
                          double amount);

    /**
     * Commit the ownership transfer for a fully-paid offer purchase. Called ONLY
     * after the economy payment has succeeded, so the region is never handed over
     * before the money moves. Idempotent and a no-op if the record isn't fully paid.
     *
     * @return whether the transfer was applied by this call
     */
    boolean finalizeOfferPurchase(@NotNull String worldGuardRegionId,
                               @NotNull UUID worldId,
                               @NotNull Party offerer);

    // --- Pay Bid ---

    /**
     * Payments are counted against the payment's total due: the price plus any buyer-paid fees.
     * {@code oldRules} marks a payment begun before sale fees, which pays the seller directly.
     * Amounts are rounded to cents, half up, and compared in whole cents.
     */
    sealed interface PayBidResult {
        /** The actor is not an authorizer of the party named. Nothing was written. */
        record NotAuthorizedToSpend() implements PayBidResult {}
        record Success(double newTotal, double remaining,
                       @NotNull Party authority, @Nullable Party titleHolder,
                       boolean oldRules) implements PayBidResult {}
        /**
         * @param fees    the fees locked for the sale; {@link FeeQuote#none(double)} under the old rules
         * @param saleRef the {@code bidId} the fee lines are kept under
         */
        record FullyPaid(@NotNull Party authority, @Nullable Party titleHolder,
                         @NotNull FeeQuote fees, boolean oldRules, int saleRef) implements PayBidResult {}
        record NoPaymentRecord() implements PayBidResult {}
        record PaymentExpired() implements PayBidResult {}
        record ExceedsAmountOwed(double amountOwed) implements PayBidResult {}
        /** An earlier instalment is still pending: its money has not been confirmed as moved. */
        record PaymentInProgress() implements PayBidResult {}
        /** The amount is zero or less once rounded to cents. Nothing was recorded. */
        record InvalidAmount() implements PayBidResult {}
    }

    /** As {@link #payOffer(String, UUID, ActorContext, Party, double)}, for a won auction. */
    @NotNull PayBidResult payBid(@NotNull String worldGuardRegionId,
                                 @NotNull UUID worldId,
                                 @NotNull ActorContext ctx,
                                 @NotNull Party bidder,
                                 double amount);

    /** {@link #payBid(String, UUID, ActorContext, Party, double)} for a player's own bid. */
    default @NotNull PayBidResult payBid(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @NotNull UUID bidderId,
                                         double amount) {
        return payBid(worldGuardRegionId, worldId, ActorContext.player(bidderId, false), Party.personal(bidderId),
                amount);
    }

    /** As {@link #confirmPayOffer}, for an auction payment. */
    boolean confirmPayBid(@NotNull String worldGuardRegionId, @NotNull UUID worldId, @NotNull Party bidder,
                          @NotNull UUID paidBy, double amount, boolean oldRules);

    /** Drops an instalment {@link #payBid} counted as pending whose money did not move. */
    void rollbackPayBid(@NotNull String worldGuardRegionId,
                        @NotNull UUID worldId,
                        @NotNull Party bidder,
                        double amount);

    /**
     * Commit the ownership transfer for a fully-paid auction bid. Called ONLY
     * after the economy payment has succeeded, so the region is never handed over
     * before the money moves. Idempotent and a no-op if the record isn't fully paid.
     *
     * @return whether the transfer was applied by this call
     */
    boolean finalizeBidPurchase(@NotNull String worldGuardRegionId,
                             @NotNull UUID worldId,
                             @NotNull Party bidder);

    // --- Expired Bidding Auctions ---

    /**
     * An auction whose bidding has closed.
     *
     * @param winner          the highest bidder, now asked to pay, or null when nobody bid
     * @param price           the winning bid, or 0 when nobody bid
     * @param totalDue        what the winner owes: the price plus the buyer's fees, as locked; 0 when nobody bid
     * @param paymentDeadline when the winner must have paid by, or null when nobody bid
     */
    record ExpiredBiddingAuction(
            @NotNull String worldGuardRegionId,
            @NotNull UUID worldId,
            @Nullable Placed winner,
            @NotNull UUID auctioneerId,
            double price,
            double totalDue,
            @Nullable LocalDateTime paymentDeadline
    ) {}

    @NotNull List<ExpiredBiddingAuction> clearExpiredBiddingAuctions();

    // --- Expired Bid Payments ---

    /**
     * @param refundAmount what the bidder had paid
     * @param worldId      null if the region row has already been deleted
     * @param oldRules     whether the payment began before sale fees, so its instalments went to the seller
     * @param refundId     the {@link DueRefund} recorded for what was paid, in the transaction that
     *                     expired the payment; null when nothing is owed back
     */
    record ExpiredBidPayment(@NotNull Placed bidder, double refundAmount, @NotNull String regionId,
                              @Nullable UUID worldId, boolean oldRules, @Nullable Integer refundId) {}

    @NotNull List<ExpiredBidPayment> clearExpiredBidPayments();

    // --- Expired Offer Payments ---

    /**
     * @param refundAmount what the offerer had paid
     * @param worldId      null if the region row has already been deleted
     * @param oldRules     whether the payment began before sale fees, so its instalments went to the seller
     * @param refundId     the {@link DueRefund} recorded for what was paid, in the transaction that
     *                     expired the payment; null when nothing is owed back
     */
    record ExpiredOfferPayment(@NotNull Placed offerer, double refundAmount, @NotNull String regionId,
                                @Nullable UUID worldId, boolean oldRules, @Nullable Integer refundId) {}

    @NotNull List<ExpiredOfferPayment> clearExpiredOfferPayments();

    /**
     * Pauses the deadline of every payment in progress under the new rules, as while the holding
     * account cannot be used and so nobody can pay: each deadline becomes the full payment
     * duration from now by the database clock, an auction's own deadline with it, and never
     * earlier than it was. Old-rules payments pay the seller, not the holding account, and are
     * left alone. The Paper plugin calls this each minute while the holding account is unusable.
     *
     * @return the number of payments whose deadline was moved
     */
    int pausePaymentDeadlines();

    // --- Sale payouts and refunds ---

    /**
     * A line of money a completed sale owes from the holding account, due to be paid now.
     *
     * @param lineKind {@code fee} or {@code proceeds}
     * @param source   what the line is for, such as a levy's name or a fee's role
     * @param worldId  the region's world
     * @param attempts  the failed payout attempts so far
     * @param salePrice the price the region sold for
     * @param auction   whether the region was sold at auction
     */
    record DuePayout(int id, @NotNull String lineKind, @NotNull String source, @NotNull Party recipient,
                     double amount, @NotNull String regionName, @Nullable UUID worldId, @NotNull Party buyer,
                     @NotNull UUID placedBy, int attempts, double salePrice, boolean auction) {}

    /**
     * A refund owed to a buyer from the holding account.
     *
     * @param reason   why it is owed, such as {@code bid-expired} or {@code region-deleted}
     * @param attempts the failed payout attempts so far
     */
    record DueRefund(int id, @NotNull Party buyer, @NotNull UUID placedBy, double amount, @NotNull String regionName,
                     @Nullable UUID worldId, @NotNull String reason, int attempts) {}

    /**
     * The payout lines due now: those of a completed sale not yet tried, and failed ones whose
     * retry interval has passed and that have attempts left.
     */
    @NotNull List<DuePayout> duePayouts();

    /**
     * Claims a payout line for this caller, so that no other run pays it too. The line must still
     * be due: claimed by nobody, paid by nobody, with attempts left and its retry interval passed.
     *
     * @return the line's failed attempts so far, read under the claim, or empty when it was not
     *         claimed
     */
    @NotNull OptionalInt claimPayout(int id);

    void markPayoutPaid(int id);

    /** Records a failed payout attempt; the line is retried after the retry interval. */
    void markPayoutFailed(int id, @NotNull String error);

    /** The pending refunds due now: never tried, or failed with the retry interval passed. */
    @NotNull List<DueRefund> dueRefunds();

    /**
     * Claims a pending refund for this caller, so that no other run pays it too. The refund must
     * still be due: claimed by nobody, with attempts left and its retry interval passed.
     *
     * @return the refund's failed attempts so far, read under the claim, or empty when it was not
     *         claimed
     */
    @NotNull OptionalInt claimRefund(int id);

    /** Removes a refund that has been paid. */
    void markRefundPaid(int id);

    /** Records a failed refund attempt; the refund is retried after the retry interval. */
    void markRefundFailed(int id, @NotNull String error);

    /**
     * The payout lines claimed and never marked paid or failed, as after a crash mid-payout. Whether
     * their money moved is unknown, so they are left for an admin and never retried automatically.
     */
    @NotNull List<DuePayout> stuckPayouts();

    /** The refunds claimed and never marked paid or failed; see {@link #stuckPayouts()}. */
    @NotNull List<DueRefund> stuckRefunds();

    /**
     * Whether the holding account holds money for any sale: instalments paid under the new rules,
     * payouts of completed sales not yet made, or refunds not yet paid.
     */
    boolean holdsSaleMoney();

    /**
     * A sale paid in full whose ownership transfer was never applied: its finalize failed, or the
     * server stopped after the final transfer. Under the new rules the money is in the holding
     * account; under the old rules it went to the seller, and only the title is left to pass.
     *
     * @param kind          an auction or an accepted offer
     * @param titleHolder   the titleholder selling, or null when the authority sells
     * @param price         the sale's price
     * @param fees          the fees locked for the sale; {@link FeeQuote#none(double)} under the old rules
     * @param oldRules      whether the payment began before sale fees, so nothing is paid out
     */
    record PendingFinalize(@NotNull Kind kind, @NotNull String regionId, @NotNull UUID worldId,
                           @NotNull Party buyer, @NotNull UUID placedBy, @Nullable Party titleHolder,
                           double price, @NotNull FeeQuote fees, boolean oldRules) {

        public enum Kind { BID, OFFER }
    }

    /** Every sale {@link PendingFinalize} describes, for the scheduler to finish. */
    @NotNull List<PendingFinalize> listFullyPaidUnfinalized();

    /**
     * An instalment counted as pending long ago and never confirmed or rolled back, as after a crash
     * while its money moved. Whether the money moved is unknown, so it is never credited or refunded
     * automatically, and its payment cannot expire until an admin clears it.
     *
     * @param kind   an auction or an accepted offer
     * @param saleId the bidId or offerId
     */
    record StuckInstalment(@NotNull PendingFinalize.Kind kind, int saleId, @NotNull String regionId,
                           @NotNull UUID worldId, @NotNull Party buyer, @NotNull UUID placedBy, double amount,
                           @NotNull LocalDateTime pendingSince) {}

    /** The instalments pending for longer than {@code minutes} by the database clock. */
    @NotNull List<StuckInstalment> stuckInstalments(int minutes);

    // --- Expired Leaseholds ---

    /**
     * @param realtyRegionId the region's stable id, which a rename does not change; see
     *                       {@link #getWorldGuardRegionId(int)}
     */
    record ExpiredLeasehold(
            @NotNull UUID tenantId,
            @NotNull Party landlord,
            @NotNull String worldGuardRegionId,
            @NotNull UUID worldId,
            int realtyRegionId
    ) {}

    @NotNull List<ExpiredLeasehold> clearExpiredLeaseholds();

    /**
     * The region's current WorldGuard name, read by its stable id; {@code null} when no region has
     * that id. A rename changes the name but not the id.
     */
    @Nullable String getWorldGuardRegionId(int realtyRegionId);

    // --- Terminated Leaseholds (scheduled termination date elapsed) ---

    /**
     * @param realtyRegionId the region's stable id, which a rename does not change; see
     *                       {@link #getWorldGuardRegionId(int)}
     */
    record TerminatedLeasehold(
            @NotNull UUID tenantId,
            @NotNull Party landlord,
            @NotNull String worldGuardRegionId,
            @NotNull UUID worldId,
            double refund,
            @NotNull String terminatedByRole,
            int realtyRegionId
    ) {}

    /**
     * Ends leaseholds whose scheduled termination date has elapsed (clears the tenant, records history)
     * and returns each with the prorated refund of prepaid-but-unused time. The economy refund itself
     * (landlord &rarr; tenant) is performed by the Paper layer.
     */
    @NotNull List<TerminatedLeasehold> clearTerminatedLeaseholds();

    // --- Aggregate Statistics ---

    /**
     * Every figure the counters below report, read in one statement. The API's
     * dashboard route wants all of them at once; asking for each was ten round trips.
     */
    @NotNull StatisticsEntity statistics();

    int countAllRegions();

    int countAllFreeholdContracts();

    int countAllLeaseholdContracts();

    int countOccupiedFreeholdContracts();

    int countOccupiedLeaseholdContracts();

    int countActiveOffers();

    int countActiveAuctions();

    int countRegionsByAuthority(@NotNull Party authority);

    @NotNull List<String> listRegionNamesByTitleHolder(@NotNull UUID playerId);

    @NotNull List<String> listRegionNamesByTenant(@NotNull UUID playerId);

    @NotNull List<String> listRegionNamesByLandlord(@NotNull Party landlord);

    int countRegionsByTitleHolder(@NotNull Party titleHolder);

    /** {@link #countRegionsByTitleHolder(Party)} for a player. */
    default int countRegionsByTitleHolder(@NotNull UUID playerId) {
        return countRegionsByTitleHolder(Party.personal(playerId));
    }

    int countRegionsByLandlord(@NotNull Party landlord);

    int countRegionsByTenant(@NotNull UUID playerId);

    int countOccupiedLeaseholdsByLandlord(@NotNull Party landlord);

    long averageLeaseholdDurationSeconds();

    double averageFreeholdPrice();

    double averageLeaseholdPrice();

    // --- Region Tags ---

    @NotNull List<String> getAllTagIds();

    /**
     * Every tag in use with its region count, in one statement and in tag-id order --
     * what {@link #getAllTagIds()} followed by {@link #countRegionsByTag(String)} per
     * tag answers, without the query per tag.
     */
    @NotNull List<TagCountEntity> countRegionsPerTag();

    /**
     * The tags on any region with this name, whatever world it is in.
     *
     * @deprecated a name is unique only within a world; use {@link #getTagIdsByRegion(String, UUID)}
     */
    @Deprecated
    @NotNull List<String> getTagIdsByRegion(@NotNull String worldGuardRegionId);

    /** The tags on the region with this name in this world. */
    @NotNull List<String> getTagIdsByRegion(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /** The names of the regions with the tag, each once, whatever world they are in. */
    @NotNull List<String> getRegionIdsByTag(@NotNull String tagId);

    int countRegionsByTag(@NotNull String tagId);

    // --- History Search ---

    record HistoryResult(@NotNull List<HistoryEntry> entries, int totalCount) {}

    @NotNull HistoryResult searchHistory(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @Nullable String eventType,
                                         @Nullable LocalDateTime since,
                                         @Nullable UUID playerId,
                                         int limit,
                                         int offset);

    // --- Player Fees ---

    sealed interface SetFeeResult {
        /**
         * @param recipient       who the fee is paid to
         * @param needsApproval   whether the fee waits for the seller's approval before it applies
         * @param previousPercent the recipient's fee it replaced, or {@code null} if it had none
         */
        record Success(@NotNull Party recipient, boolean needsApproval, @Nullable Double previousPercent)
                implements SetFeeResult {}
        record NoFreehold() implements SetFeeResult {}
        /** The actor holds no role on the region: not its titleholder, an agent, or its authority. */
        record NotAllowed() implements SetFeeResult {}
        /** The fee was to be set for the authority by someone who does not manage it. */
        record NotAuthorityManager() implements SetFeeResult {}
        /** The recipient already has this fee, on the same side at the same percentage, under the same role. */
        record NoChange() implements SetFeeResult {}
        /** A listener cancelled the {@code FeeChangeEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements SetFeeResult {}
        /**
         * The region has a sale in progress: an auction that has not ended, whether still taking
         * bids or waiting for a bidder to pay, or an offer not yet accepted. The fee would raise
         * what its buyer pays: a new buyer-paid fee, a higher one, or a seller-paid fee moved to
         * the buyer.
         */
        record SaleOpen() implements SetFeeResult {}
    }

    /**
     * Sets the actor's fee on a freehold, replacing any fee the same recipient already has there.
     * The fee is paid to the actor personally, or with {@code asAuthority} to the authority. It is
     * recorded under the role the actor holds: {@code titleholder}, else {@code agent}, else
     * {@code authority} when the actor personally is the authority. A buyer-paid fee applies at
     * once; a seller-paid fee applies at once only when the seller sets it or receives it, and
     * otherwise waits for the seller's approval. While the region has an auction not yet ended or
     * an offer not yet accepted, a fee that would raise what the buyer pays is refused with
     * {@link SetFeeResult.SaleOpen}; lowering a fee, or any seller-paid fee, still goes ahead.
     *
     * @param percent     the percentage of the price; must be greater than 0
     * @param asAuthority whether the fee is paid to the authority, which the actor must manage
     * @throws IllegalArgumentException when {@code percent} is not greater than 0
     */
    @NotNull SetFeeResult setFee(@NotNull String worldGuardRegionId,
                                 @NotNull UUID worldId,
                                 @NotNull ActorContext ctx,
                                 double percent,
                                 @NotNull FeeSide side,
                                 boolean asAuthority);

    sealed interface RemoveFeeResult {
        record Success() implements RemoveFeeResult {}
        record NoFreehold() implements RemoveFeeResult {}
        /** The recipient has no fee on the region. */
        record NoFee() implements RemoveFeeResult {}
        record NotAuthorityManager() implements RemoveFeeResult {}
    }

    /**
     * Removes the fee paid to the actor, or with {@code asAuthority} the fee paid to the authority.
     */
    @NotNull RemoveFeeResult removeFee(@NotNull String worldGuardRegionId,
                                       @NotNull UUID worldId,
                                       @NotNull ActorContext ctx,
                                       boolean asAuthority);

    sealed interface ResolveFeeResult {
        record Success(@NotNull FeeSide side, double percent) implements ResolveFeeResult {}
        record NoFreehold() implements ResolveFeeResult {}
        /** The actor is not the seller: the titleholder, or a manager of the authority while there is none. */
        record NotSeller() implements ResolveFeeResult {}
        /** The recipient has no seller-paid fee awaiting approval on the region. */
        record NoPendingFee() implements ResolveFeeResult {}
    }

    /** The seller approves the seller-paid fee paid to {@code recipient}, so it applies to sales. */
    @NotNull ResolveFeeResult approveFee(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @NotNull ActorContext ctx,
                                         @NotNull Party recipient);

    /** The seller refuses the seller-paid fee paid to {@code recipient}, which deletes it. */
    @NotNull ResolveFeeResult rejectFee(@NotNull String worldGuardRegionId,
                                        @NotNull UUID worldId,
                                        @NotNull ActorContext ctx,
                                        @NotNull Party recipient);

    /**
     * One fee that may apply to a sale of a region.
     *
     * @param source    the levy's name, or for a player fee its role label, such as {@code agent fee}
     *                  (see {@link FeeLine#playerFeeSource(String)})
     * @param recipient who receives it; {@code null} for a levy paid to the region's authority
     * @param side      who pays it
     * @param rate      the rate for display, such as {@code 3%} or {@code 2–8% by plots held}
     * @param approved  whether it applies to sales; a levy always does
     * @param role      the role a player fee was set under, or {@code null} for the levy
     */
    record FeeListing(@NotNull String source,
                      @Nullable Party recipient,
                      @NotNull FeeSide side,
                      @NotNull String rate,
                      boolean approved,
                      @Nullable String role) {}

    /**
     * The fees on a freehold: the levy that applies first, when one does, then the player fees
     * in the order they were set. Empty when the region has no freehold.
     */
    @NotNull List<FeeListing> listFees(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    // --- Levies ---

    sealed interface SetLevyResult {
        /**
         * @param previous the levy chosen before, or {@code null} if there was none
         * @param pinned   for an authority's choice, how many of its freeholds with a sale in
         *                 progress were given their current levy as their own choice, so that it does
         *                 not change under their buyers; always 0 for one freehold's choice
         */
        record Success(@Nullable String previous, int pinned) implements SetLevyResult {
            public Success(@Nullable String previous) {
                this(previous, 0);
            }
        }
        record NoFreehold() implements SetLevyResult {}
        record NotAuthorityManager() implements SetLevyResult {}
        /** No levy of that name is defined. */
        record UnknownLevy() implements SetLevyResult {}
        /** The levy is limited to another kind of authority than the one it would apply to. */
        record WrongAuthorityKind() implements SetLevyResult {}
        /** That levy is already chosen, or there is no choice to clear. */
        record NoChange() implements SetLevyResult {}
        /** A listener cancelled the {@code LevyChangeEvent}. Only {@code RealtyPaperApi} returns this. */
        record Cancelled() implements SetLevyResult {}
        /**
         * A sale is in progress (an auction still taking bids or waiting for a bidder to pay, or
         * an offer not yet accepted), so the levy may not change. For one freehold, {@code plots}
         * is 1. For an authority's choice, it is how many of its freeholds with a sale in progress
         * have no levy now: gaining one would charge their buyers more, and having none, they
         * cannot be pinned to it.
         */
        record SaleOpen(int plots) implements SetLevyResult {}
    }

    /**
     * Chooses the levy for one freehold. The actor must manage its authority, or bypass. The name
     * is matched without regard to case, and the levy's own name is stored. Refused with
     * {@link SetLevyResult.SaleOpen} while the freehold has an auction not yet ended or an offer not
     * yet accepted, as is {@link #clearRegionLevy}.
     */
    @NotNull SetLevyResult setRegionLevy(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @NotNull ActorContext ctx,
                                         @NotNull String levyName);

    /** Clears one freehold's levy choice, so it falls back to its authority's choice or the default. */
    @NotNull SetLevyResult clearRegionLevy(@NotNull String worldGuardRegionId,
                                           @NotNull UUID worldId,
                                           @NotNull ActorContext ctx);

    /**
     * Chooses the levy for every freehold of {@code authority}, including those it gains later.
     * The actor must manage the authority, or bypass.
     * <p>
     * A freehold with an auction not yet ended or an offer not yet accepted, and no levy of its own,
     * keeps the levy it uses now: that levy becomes its own choice, counted in
     * {@link SetLevyResult.Success#pinned()}. If such a freehold uses no levy now but would gain
     * one, the whole change is refused with {@link SetLevyResult.SaleOpen}. {@link
     * #clearAuthorityLevy} does the same.
     */
    @NotNull SetLevyResult setAuthorityLevy(@NotNull Party authority,
                                            @NotNull ActorContext ctx,
                                            @NotNull String levyName);

    /** Clears the authority's levy choice, so its freeholds use their own choice or the default. */
    @NotNull SetLevyResult clearAuthorityLevy(@NotNull Party authority, @NotNull ActorContext ctx);

    /** Every levy the server defines. */
    @NotNull List<LevyDefinition> listLevies();

    /** Every levy name chosen for a region or an authority, each once, whether or not the catalog has it. */
    @NotNull List<String> listChosenLevyNames();

    /**
     * The levy a freehold uses: its own choice, else its authority's choice, else the default
     * levy. A choice naming a levy that is no longer defined is skipped.
     *
     * @return the levy's name, or {@code null} when none applies or the region has no freehold
     */
    @Nullable String chosenLevy(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    // --- Plot access ---

    enum AddAccessResult { ADDED, ALREADY_ADDED, NOT_REGISTERED }

    /**
     * Lets an account's people build on a region.
     *
     * @param account  a firm's or government account; a system account has no people
     * @param roleName the firm's role, or {@code ""} for everyone; matched without regard to case
     * @param addedBy  who adds it, or {@code null} for the console
     */
    @NotNull AddAccessResult addPlotAccess(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                                           @NotNull Party.Account account, @NotNull String roleName,
                                           @Nullable UUID addedBy);

    /** @return whether the region had this entry */
    boolean removePlotAccess(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                             @NotNull Party.Account account, @NotNull String roleName);

    /** The region's entries and records; empty when it is not registered. */
    @NotNull PlotAccessState plotAccess(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /**
     * Whether the freehold's title changed hands in the last {@code window}. WorldGuard follows a
     * title a moment after the database does, so until then its lists may still be the last holder's.
     */
    boolean titleMovedWithin(@NotNull String worldGuardRegionId, @NotNull UUID worldId, @NotNull Duration window);

    /**
     * Who may build on a region because of an account.
     *
     * @param titleHolder the freehold's titleholder, or {@code null} when it has none or is no freehold
     * @param entries     the accounts and roles let in, oldest first
     * @param recorded    the WorldGuard members Realty added because of an entry
     */
    record PlotAccessState(@Nullable Party titleHolder, @NotNull List<PlotAccessEntity> entries,
                           @NotNull Set<UUID> recorded) {
    }

    /** Every region that an account or group holds, or that has an entry or a recorded member. */
    @NotNull List<SyncedPlot> listSyncedPlots();

    record SyncedPlot(@NotNull String regionId, @NotNull UUID worldId, @NotNull PlotAccessState access) {
    }

    /** Records the members Realty adds to a region because of an entry, and forgets others. */
    void recordAccessMembers(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                             @NotNull Set<UUID> added, @NotNull Set<UUID> forgotten);

    /** Removes every entry and record of a region, as when its members are cleared. */
    void clearPlotAccess(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    // --- Closed firms ---

    /**
     * Every business account that a title, lease, authority, levy, standing fee, purchase, unpaid fee
     * line, refund or access entry names. One that only history names is left out.
     */
    @NotNull List<Party.Account> listBusinessAccountsInUse();

    /** Every region on which {@link #succeedParty} has something of the account's to pass on. */
    @NotNull List<RegionRef> regionsNaming(@NotNull Party.Account account);

    record RegionRef(@NotNull String regionId, @NotNull UUID worldId) {
    }

    /**
     * Passes a closed firm's place on one region to its proprietor: titles, leases, authority and
     * standing fees become the proprietor's, the firm's purchases are withdrawn and its access entries
     * deleted. Price, listing, agents and offers received stay. When the proprietor becomes the seller,
     * their own purchases there are withdrawn too. Repeating it changes nothing.
     *
     * <p>Nothing happens while a purchase to withdraw has an instalment under way or is paid in full,
     * or while its refund has no holding account to come from. Try again later.</p>
     */
    @NotNull Succession succeedParty(@NotNull String worldGuardRegionId, @NotNull UUID worldId,
                                     @NotNull Party.Account from, @NotNull Party.Personal to);

    /** What passed on one region. */
    record Succession(boolean title, boolean landlord, boolean authority, boolean accessEntries) {
        public static final Succession NOTHING = new Succession(false, false, false, false);
    }

    /**
     * Passes on what no region holds: the levy chosen as an authority, unpaid fee lines and pending
     * refunds. One whose transfer is under way is left alone, so repeat it later.
     */
    void succeedPartyElsewhere(@NotNull Party.Account from, @NotNull Party.Personal to);

    // --- Schematics ---

    /**
     * Stores {@code data} as the region's schematic, replacing any previous capture.
     *
     * @return {@code false} when no such region is registered, so nothing was stored
     */
    boolean storeSchematic(@NotNull String worldGuardRegionId,
                           @NotNull UUID worldId,
                           byte @NotNull [] data);

    /**
     * The region's most recent schematic, or {@code null} if it has never been captured.
     */
    byte @Nullable [] getSchematic(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /**
     * Deletes the region's captured schematic.
     *
     * @return whether there was one
     */
    boolean deleteSchematic(@NotNull String worldGuardRegionId, @NotNull UUID worldId);
}
