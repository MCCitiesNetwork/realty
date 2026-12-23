package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Who may do what on a freehold whose titleholder is an account: a member manages it, an authorizer
 * also disposes of it, and an outsider does neither. The admin bypass lifts the check only where an
 * action already had one.
 */
class TitleholderTiersTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final String REGION = "firm_plot";
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID AGENT = UUID.randomUUID();
    private static final Party AUTHORITY = Party.account(1, AccountKind.GOVERNMENT);
    private static final Party FIRM = Party.account(42, AccountKind.BUSINESS);
    private static final Party FIRM_GROUP = Party.group("acme", 42, AccountKind.BUSINESS);

    private static final ActorContext MEMBER = new ActorContext(PLAYER, Set.of(FIRM), Set.of(), false);
    private static final ActorContext AUTHORIZER = new ActorContext(PLAYER, Set.of(FIRM), Set.of(FIRM), false);
    private static final ActorContext OUTSIDER = ActorContext.player(PLAYER, false);
    private static final ActorContext ADMIN = ActorContext.player(PLAYER, true);
    private static final ActorContext AUTHORITY_MANAGER =
            new ActorContext(PLAYER, Set.of(AUTHORITY), Set.of(AUTHORITY), false);

    /** An action, and whether a member, an authorizer, an outsider and an admin may take it. */
    private enum Action {
        SET_PRICE(false, true, false, true, (region, ctx) ->
                logic.setPrice(region, WORLD_ID, 900, ctx, false) instanceof RealtyBackend.SetPriceResult.Success),
        SET_TITLEHOLDER(false, true, false, true, (region, ctx) ->
                logic.setTitleHolder(region, WORLD_ID, Party.personal(OTHER), ctx)
                        instanceof RealtyBackend.SetTitleHolderResult.Success),
        TRANSFER(false, true, false, true, (region, ctx) ->
                logic.transferTitleHolder(region, WORLD_ID, Party.personal(OTHER), ctx)
                        instanceof RealtyBackend.SetTitleHolderResult.Success),
        CREATE_AUCTION(false, true, false, false, (region, ctx) ->
                logic.createAuction(region, WORLD_ID, ctx, 3600, 3600, 100, 10)
                        instanceof RealtyBackend.CreateAuctionResult.Success),
        ACCEPT_OFFER(false, true, false, false, (region, ctx) -> {
            offerFromOther(region);
            return logic.acceptOffer(region, WORLD_ID, ctx, OTHER) instanceof RealtyBackend.AcceptOfferResult.Success;
        }),
        UNSET_PRICE(true, true, false, true, (region, ctx) ->
                logic.unsetPrice(region, WORLD_ID, ctx) instanceof RealtyBackend.UnsetPriceResult.Success),
        CANCEL_AUCTION(true, true, false, true, (region, ctx) -> {
            auction(region);
            RealtyBackend.CancelAuctionResult result = logic.cancelAuction(region, WORLD_ID, ctx);
            Assertions.assertEquals(result.deleted() == 0, result.notAuthorized());
            return result.deleted() == 1;
        }),
        REJECT_OFFER(true, true, false, false, (region, ctx) -> {
            offerFromOther(region);
            return logic.rejectOffer(region, WORLD_ID, ctx, OTHER) instanceof RealtyBackend.RejectOfferResult.Success;
        }),
        REJECT_ALL_OFFERS(true, true, false, false, (region, ctx) ->
                logic.rejectAllOffers(region, WORLD_ID, ctx) instanceof RealtyBackend.RejectAllOffersResult.Success),
        TOGGLE_OFFERS(true, true, false, true, (region, ctx) ->
                logic.toggleOffers(region, WORLD_ID, ctx, true) instanceof RealtyBackend.ToggleOffersResult.Success),
        INVITE_AGENT(false, true, false, false, (region, ctx) ->
                logic.inviteAgent(region, WORLD_ID, ctx, ActorContext.player(OTHER, false), false)
                        instanceof RealtyBackend.InviteAgentResult.Success),
        APPROVE_FEE(false, true, false, true, (region, ctx) -> {
            pendingAgentFee(region);
            return logic.approveFee(region, WORLD_ID, ctx, Party.personal(AGENT))
                    instanceof RealtyBackend.ResolveFeeResult.Success;
        }),
        REJECT_FEE(false, true, false, true, (region, ctx) -> {
            pendingAgentFee(region);
            return logic.rejectFee(region, WORLD_ID, ctx, Party.personal(AGENT))
                    instanceof RealtyBackend.ResolveFeeResult.Success;
        }),
        SET_FEE(false, true, false, false, (region, ctx) ->
                logic.setFee(region, WORLD_ID, ctx, 2, FeeSide.SELLER, false)
                        instanceof RealtyBackend.SetFeeResult.Success);

        private final boolean member;
        private final boolean authorizer;
        private final boolean outsider;
        private final boolean admin;
        private final BiPredicate<String, ActorContext> attempt;

        Action(boolean member, boolean authorizer, boolean outsider, boolean admin,
               BiPredicate<String, ActorContext> attempt) {
            this.member = member;
            this.authorizer = authorizer;
            this.outsider = outsider;
            this.admin = admin;
            this.attempt = attempt;
        }
    }

    private static void freehold(String regionId, Party titleHolder) {
        Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 500.0, AUTHORITY, titleHolder));
    }

    private static void offerFromOther(String regionId) {
        logic.toggleOffers(regionId, WORLD_ID, ActorContext.console(), true);
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer(regionId, WORLD_ID, ActorContext.player(OTHER, false), 400, false));
    }

    private static void auction(String regionId) {
        Assertions.assertInstanceOf(RealtyBackend.CreateAuctionResult.Success.class,
                logic.createAuction(regionId, WORLD_ID,
                        new ActorContext(OTHER, Set.of(AUTHORITY), Set.of(), false), 3600, 3600, 100, 10));
    }

    private static void pendingAgentFee(String regionId) {
        try (SqlSessionWrapper wrapper = database.openSession(true)) {
            wrapper.freeholdContractSanctionedAuctioneerMapper().insert(regionId, WORLD_ID, AGENT);
        }
        RealtyBackend.SetFeeResult.Success set = Assertions.assertInstanceOf(RealtyBackend.SetFeeResult.Success.class,
                logic.setFee(regionId, WORLD_ID, ActorContext.player(AGENT, false), 3, FeeSide.SELLER, false));
        Assertions.assertTrue(set.needsApproval());
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void eachTierOnAnAccountsPlot(Action action) {
        List<ActorContext> actors = List.of(MEMBER, AUTHORIZER, OUTSIDER, ADMIN);
        List<Boolean> expected = List.of(action.member, action.authorizer, action.outsider, action.admin);
        for (int i = 0; i < actors.size(); i++) {
            String regionId = REGION + i;
            freehold(regionId, FIRM);
            Assertions.assertEquals(expected.get(i), action.attempt.test(regionId, actors.get(i)),
                    action + " by " + List.of("member", "authorizer", "outsider", "admin").get(i));
        }
    }

    @Test
    void managerOfTheAuthority_keepsItsRightsOnAnUnsoldPlot() {
        for (Action action : List.of(Action.SET_PRICE, Action.TRANSFER, Action.CREATE_AUCTION, Action.UNSET_PRICE,
                Action.REJECT_ALL_OFFERS, Action.TOGGLE_OFFERS)) {
            String regionId = REGION + action;
            freehold(regionId, null);
            Assertions.assertTrue(action.attempt.test(regionId, AUTHORITY_MANAGER), action.name());
        }
        freehold(REGION, null);
        auction(REGION);
        Assertions.assertEquals(1, logic.cancelAuction(REGION, WORLD_ID, AUTHORITY_MANAGER).deleted());
    }

    @Test
    void managerOfTheAuthority_runsTheOffersOfAFirmsPlot_butNotItsPrice() {
        freehold(REGION, FIRM);
        Assertions.assertTrue(Action.REJECT_ALL_OFFERS.attempt.test(REGION, AUTHORITY_MANAGER));
        Assertions.assertFalse(Action.SET_PRICE.attempt.test(REGION, AUTHORITY_MANAGER));
    }

    @Test
    void cancelAuction_withoutAnAuction_isNotARefusal() {
        freehold(REGION, FIRM);
        RealtyBackend.CancelAuctionResult result = logic.cancelAuction(REGION, WORLD_ID, OUTSIDER);
        Assertions.assertEquals(0, result.deleted());
        Assertions.assertFalse(result.notAuthorized());
    }

    @Test
    void cancelAuction_byAStranger_leavesTheAuction() {
        freehold(REGION, FIRM);
        auction(REGION);
        Assertions.assertTrue(logic.cancelAuction(REGION, WORLD_ID, OUTSIDER).notAuthorized());
        Assertions.assertNotNull(logic.getRegionInfo(REGION, WORLD_ID).auction());
    }

    // --- Receiving a title ---

    @Test
    void givingATitleToAFirm_needsAnAuthorizerOfIt() {
        Party own = Party.personal(PLAYER);
        freehold(REGION, own);
        for (ActorContext notAuthorizer : List.of(OUTSIDER, MEMBER)) {
            Assertions.assertInstanceOf(RealtyBackend.SetTitleHolderResult.NotAuthorized.class,
                    logic.transferTitleHolder(REGION, WORLD_ID, FIRM, notAuthorizer));
            Assertions.assertInstanceOf(RealtyBackend.SetTitleHolderResult.NotAuthorized.class,
                    logic.setTitleHolder(REGION, WORLD_ID, FIRM, notAuthorizer));
        }
        Assertions.assertEquals(own, logic.getFreeholdContract(REGION, WORLD_ID).titleHolderParty());

        Assertions.assertInstanceOf(RealtyBackend.SetTitleHolderResult.Success.class,
                logic.transferTitleHolder(REGION, WORLD_ID, FIRM, AUTHORIZER));
        Assertions.assertEquals(FIRM, logic.getFreeholdContract(REGION, WORLD_ID).titleHolderParty());
    }

    @Test
    void anAdmin_mayGiveATitleToAFirmTheyDoNotManage() {
        freehold(REGION, Party.personal(OTHER));
        Assertions.assertInstanceOf(RealtyBackend.SetTitleHolderResult.Success.class,
                logic.transferTitleHolder(REGION, WORLD_ID, FIRM, ADMIN));
    }

    // --- Agents ---

    @Test
    void whoeverActsForTheHolder_cannotBeItsAgent() {
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Created.class, logic.mapGroup("acme",
                        new Party.Account(42, AccountKind.BUSINESS)));
        freehold(REGION, FIRM_GROUP);
        ActorContext authorizerOutsideTheGroup =
                new ActorContext(PLAYER, Set.of(), Set.of(FIRM_GROUP), false);
        ActorContext member = new ActorContext(OTHER, Set.of(FIRM_GROUP), Set.of(), false);

        for (ActorContext invitee : List.of(authorizerOutsideTheGroup, member)) {
            Assertions.assertInstanceOf(RealtyBackend.InviteAgentResult.IsTitleHolder.class,
                    logic.inviteAgent(REGION, WORLD_ID, authorizerOutsideTheGroup, invitee, true));
        }
    }

    @Test
    void inviteeWhoJoinsTheHolderBeforeAccepting_isRefused() {
        freehold(REGION, FIRM);
        Assertions.assertInstanceOf(RealtyBackend.InviteAgentResult.Success.class,
                logic.inviteAgent(REGION, WORLD_ID, AUTHORIZER, ActorContext.player(OTHER, false), false));

        Assertions.assertInstanceOf(RealtyBackend.AcceptAgentInviteResult.IsTitleHolder.class,
                logic.acceptAgentInvite(REGION, WORLD_ID,
                        new ActorContext(OTHER, Set.of(FIRM), Set.of(), false), true));
        Assertions.assertFalse(isAgent(OTHER));
    }

    @Test
    void agentsAndInvites_endWithTheTitleTheyWereGivenUnder() {
        List<BiPredicate<String, Party>> moves = List.of(
                (region, to) -> logic.transferTitleHolder(region, WORLD_ID, to, ADMIN)
                        instanceof RealtyBackend.SetTitleHolderResult.Success,
                (region, to) -> logic.setTitleHolder(region, WORLD_ID, to, ADMIN)
                        instanceof RealtyBackend.SetTitleHolderResult.Success);
        freehold(REGION, FIRM);
        Party next = Party.personal(PLAYER);
        for (BiPredicate<String, Party> move : moves) {
            ActorContext seller = new ActorContext(PLAYER, Set.of(FIRM), Set.of(FIRM), false);
            Assertions.assertInstanceOf(RealtyBackend.InviteAgentResult.Success.class,
                    logic.inviteAgent(REGION, WORLD_ID, seller, ActorContext.player(AGENT, false), false));
            Assertions.assertInstanceOf(RealtyBackend.AcceptAgentInviteResult.Success.class,
                    logic.acceptAgentInvite(REGION, WORLD_ID, ActorContext.player(AGENT, false), false));
            Assertions.assertInstanceOf(RealtyBackend.InviteAgentResult.Success.class,
                    logic.inviteAgent(REGION, WORLD_ID, seller, ActorContext.player(OTHER, false), false));

            Assertions.assertTrue(move.test(REGION, next));

            Assertions.assertFalse(isAgent(AGENT));
            Assertions.assertInstanceOf(RealtyBackend.AcceptAgentInviteResult.NotFound.class,
                    logic.acceptAgentInvite(REGION, WORLD_ID, ActorContext.player(OTHER, false), false));
            next = FIRM;
        }
    }

    private static boolean isAgent(UUID player) {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.freeholdContractSanctionedAuctioneerMapper()
                    .existsByRegionAndAuctioneer(REGION, WORLD_ID, player);
        }
    }

    // --- Conflict of interest ---

    @Test
    void memberOfTheHolder_cannotBuy_withoutThePermission() {
        freehold(REGION, FIRM);
        Assertions.assertInstanceOf(RealtyBackend.BuyResult.IsTitleHolder.class,
                logic.executeBuy(REGION, WORLD_ID, MEMBER, false));
        Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                logic.executeBuy(REGION, WORLD_ID, MEMBER, true));
    }

    @Test
    void memberOfTheHolder_cannotBidOrOffer_withoutThePermission() {
        freehold(REGION, FIRM);
        logic.toggleOffers(REGION, WORLD_ID, ActorContext.console(), true);
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.IsOwner.class,
                logic.placeOffer(REGION, WORLD_ID, MEMBER, 400, false));
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer(REGION, WORLD_ID, MEMBER, 400, true));

        freehold(REGION + "_auction", FIRM);
        auction(REGION + "_auction");
        Assertions.assertInstanceOf(RealtyBackend.BidResult.IsOwner.class,
                logic.performBid(REGION + "_auction", WORLD_ID, MEMBER, 200, false));
        Assertions.assertInstanceOf(RealtyBackend.BidResult.Success.class,
                logic.performBid(REGION + "_auction", WORLD_ID, MEMBER, 200, true));
    }

    @Test
    void theHoldersOwnGroup_neverBuysFromIt_evenWithThePermission() {
        freehold(REGION, FIRM);
        var contract = logic.getFreeholdContract(REGION, WORLD_ID);
        ActorContext authorizer = new ActorContext(PLAYER, Set.of(FIRM_GROUP), Set.of(FIRM_GROUP), false);
        Assertions.assertTrue(RealtyBackendImpl.conflictsWithTitleholder(contract, FIRM_GROUP, authorizer, true));
        Assertions.assertTrue(RealtyBackendImpl.conflictsWithTitleholder(contract, FIRM, AUTHORIZER, true));
        Assertions.assertFalse(RealtyBackendImpl.conflictsWithTitleholder(contract,
                Party.personal(PLAYER), AUTHORIZER, true));
    }

    @Test
    void theAuthoritysOwnGroup_neverBuysFromIt_evenWithThePermission() {
        Party group = Party.group("state", 1, AccountKind.GOVERNMENT);
        ActorContext ctx = new ActorContext(PLAYER, Set.of(group), Set.of(group), false);
        Assertions.assertTrue(RealtyBackendImpl.conflictsWithAuthority(AUTHORITY, group, ctx, true));
        Assertions.assertFalse(RealtyBackendImpl.conflictsWithAuthority(AUTHORITY, Party.personal(PLAYER), ctx, true));
    }

    // --- Fees ---

    @Test
    void aFeeSetByAnAuthorizer_isPaidToTheAccount_andRemovedByOne() {
        freehold(REGION, FIRM);
        RealtyBackend.SetFeeResult.Success set = Assertions.assertInstanceOf(RealtyBackend.SetFeeResult.Success.class,
                logic.setFee(REGION, WORLD_ID, AUTHORIZER, 2, FeeSide.BUYER, false));
        Assertions.assertEquals(FIRM, set.recipient());
        Assertions.assertFalse(set.needsApproval());

        Assertions.assertInstanceOf(RealtyBackend.RemoveFeeResult.NoFee.class,
                logic.removeFee(REGION, WORLD_ID, MEMBER, false));
        Assertions.assertInstanceOf(RealtyBackend.RemoveFeeResult.Success.class,
                logic.removeFee(REGION, WORLD_ID,
                        new ActorContext(OTHER, Set.of(FIRM), Set.of(FIRM), false), false));
        Assertions.assertTrue(logic.listFees(REGION, WORLD_ID).isEmpty());
    }
}
