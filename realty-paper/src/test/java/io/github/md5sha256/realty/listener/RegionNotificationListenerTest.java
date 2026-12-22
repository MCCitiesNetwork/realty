package io.github.md5sha256.realty.listener;

import com.google.common.util.concurrent.MoreExecutors;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.FeeLine;
import io.github.md5sha256.realty.api.FeeQuote;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.LeaseholdRoles;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.AuctionBidPlacedEvent;
import io.github.md5sha256.realty.api.event.AuctionCancelledEvent;
import io.github.md5sha256.realty.api.event.AuctionPaymentExpiredEvent;
import io.github.md5sha256.realty.api.event.AuctionWonPurchaseEvent;
import io.github.md5sha256.realty.api.event.FeePaidEvent;
import io.github.md5sha256.realty.api.event.LeaseExpiredEvent;
import io.github.md5sha256.realty.api.event.LeaseModificationResolvedEvent;
import io.github.md5sha256.realty.api.event.OfferAcceptedEvent;
import io.github.md5sha256.realty.api.event.OfferPaymentExpiredEvent;
import io.github.md5sha256.realty.api.event.OfferPlacedEvent;
import io.github.md5sha256.realty.api.event.OfferPurchaseCompletedEvent;
import io.github.md5sha256.realty.api.event.OfferRejectedEvent;
import io.github.md5sha256.realty.api.event.OfferWithdrawnEvent;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.api.event.RefundPaidEvent;
import io.github.md5sha256.realty.api.event.RegionBoughtEvent;
import io.github.md5sha256.realty.api.event.RegionRentedEvent;
import io.github.md5sha256.realty.api.event.SaleProceedsPaidEvent;
import io.github.md5sha256.realty.api.event.ScheduledSubregionDeletedEvent;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.notify.PartyNotices;
import io.github.md5sha256.realty.notify.PartyRecipients;
import io.github.md5sha256.realty.settings.AccountManagers;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountMember;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A non-player landlord (an account or a group) is told through the people who act for it, and
 * must never crash a notification or suppress the notice going to the other, player, party.
 */
@ExtendWith(MockitoExtension.class)
class RegionNotificationListenerTest {

    private static final UUID LANDLORD = UUID.randomUUID();
    private static final UUID TENANT = UUID.randomUUID();

    @Mock
    private RealtyEventDispatch events;

    @Mock
    private Server server;

    private TreasuryApi treasury;
    private Permission vaultPermission;
    private Logger logger;
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.EPOCH);
    private final Clock clock = mock(Clock.class, call -> now.get());
    private RegionNotificationListener listener;
    private WorldGuardRegion region;

    @BeforeEach
    void setUp() {
        // A real MessageContainer never throws: an unset key just renders as itself.
        treasury = mock(TreasuryApi.class);
        vaultPermission = mock(Permission.class);
        logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        ExecutorService sameThread = MoreExecutors.newDirectExecutorService();
        listener = listenerRunningDatabaseWorkOn(sameThread);
        ProtectedRegion protectedRegion = mock(ProtectedRegion.class);
        // Unused by the account-landlord case, which returns before rendering any text.
        lenient().when(protectedRegion.getId()).thenReturn("region-1");
        region = new WorldGuardRegion(protectedRegion, mock(World.class));
        // A rendered notice names the tenant by player name, so the offline-player lookup has to resolve.
        OfflinePlayer offlineTenant = mock(OfflinePlayer.class);
        lenient().when(offlineTenant.getName()).thenReturn("Tenant");
        lenient().when(server.getOfflinePlayer(TENANT)).thenReturn(offlineTenant);
    }

    private RegionNotificationListener listenerRunningDatabaseWorkOn(ExecutorService database) {
        AtomicReference<Settings> settings = new AtomicReference<>(new Settings(null, null, null, null,
                new SimpleDateFormat("yyyy"), 0, 0, 0, 0, List.of(), null, 0, 0, 0, 0, AccountManagers.MEMBERS, 300));
        PartyNames names = new PartyNames(server, treasury, Clock.systemUTC());
        MessageContainer messages = ShippedMessages.load();
        return new RegionNotificationListener(messages, names,
                new PartyNotices(events, new PartyRecipients(server, treasury, vaultPermission, settings), names, messages,
                        new ExecutorState(Runnable::run, database, database), logger), settings, clock);
    }

    @Test
    void aFirmsName_isReadOnTheDatabaseExecutor() {
        List<Runnable> queued = new ArrayList<>();
        ExecutorService database = mock(ExecutorService.class);
        Mockito.doAnswer(call -> queued.add(call.getArgument(0))).when(database).execute(any());
        when(treasury.getAccountById(77)).thenReturn(Account.builder().accountId(77).displayName("Acme").build());

        listenerRunningDatabaseWorkOn(database).onOfferPlaced(new OfferPlacedEvent(region, FIRM, TENANT,
                Party.personal(LANDLORD), 500));

        Mockito.verifyNoInteractions(treasury);
        queued.forEach(Runnable::run);
        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(LANDLORD), notice.getTargets());
        Assertions.assertTrue(noticeText(notice).contains("Acme (business) placed an offer"), noticeText(notice));
        Assertions.assertFalse(noticeText(notice).contains("(for "), noticeText(notice));
    }

    @Test
    void aFirmsPeople_areToldWhichFirmANoticeIsFor() {
        firmIsRunByBossAndPartner();
        when(treasury.getAccountById(77)).thenReturn(Account.builder().accountId(77).displayName("Acme").build());

        listener.onOfferRejected(new OfferRejectedEvent(region, LANDLORD, FIRM, TENANT));
        listener.onOfferPlaced(new OfferPlacedEvent(region, Party.personal(TENANT), TENANT, FIRM, 500));

        for (RealtyNotificationEvent notice : notices(2)) {
            Assertions.assertTrue(noticeText(notice).endsWith("(for Acme (business))"), noticeText(notice));
        }
    }

    /** Making and withdrawing an offer is free, and each notice reaches everyone in the firm. */
    @Test
    void anOffererWhoRepeatsOffers_stopsReachingAFirmsPeople_untilTheWindowEnds() {
        firmIsRunByBossAndPartner();
        lenient().when(treasury.getAccountById(77))
                .thenReturn(Account.builder().accountId(77).displayName("Acme").build());
        Party tenant = Party.personal(TENANT);
        for (int i = 0; i < 10; i++) {
            listener.onOfferPlaced(new OfferPlacedEvent(region, tenant, TENANT, FIRM, 500));
            listener.onOfferWithdrawn(new OfferWithdrawnEvent(region, tenant, FIRM));
        }
        notices(RegionNotificationListener.OFFER_NOTICE_LIMIT);

        listener.onOfferPlaced(new OfferPlacedEvent(region, Party.account(78, AccountKind.BUSINESS), TENANT, FIRM, 500));
        notices(RegionNotificationListener.OFFER_NOTICE_LIMIT + 1);

        now.set(Instant.EPOCH.plus(RegionNotificationListener.OFFER_NOTICE_WINDOW));
        listener.onOfferPlaced(new OfferPlacedEvent(region, tenant, TENANT, FIRM, 500));
        notices(RegionNotificationListener.OFFER_NOTICE_LIMIT + 2);
    }

    @Test
    void aNoticeIsSent_whenTheFirmsNameCannotBeRead() {
        firmIsRunByBossAndPartner();
        when(treasury.getAccountById(77)).thenThrow(new IllegalStateException("treasury is down"));

        listener.onOfferPlaced(new OfferPlacedEvent(region, FIRM, TENANT, Party.personal(LANDLORD), 500));
        listener.onOfferRejected(new OfferRejectedEvent(region, LANDLORD, FIRM, TENANT));

        List<RealtyNotificationEvent> sent = notices(2);
        Assertions.assertTrue(noticeText(sent.get(0)).contains("#77 placed an offer"), noticeText(sent.get(0)));
        Assertions.assertTrue(noticeText(sent.get(1)).endsWith("(for #77)"), noticeText(sent.get(1)));
    }

    @Test
    void rentedFromAPlayerLandlord_notifiesTheLandlord() {
        RegionRentedEvent event = new RegionRentedEvent(
                region, TENANT, Party.personal(LANDLORD), 10.0, 60L);

        listener.onRegionRented(event);

        ArgumentCaptor<RealtyNotificationEvent> captor = ArgumentCaptor.forClass(RealtyNotificationEvent.class);
        verify(events, times(1)).fireSync(captor.capture());
        Assertions.assertEquals(List.of(LANDLORD), captor.getValue().getTargets());
    }

    @Test
    void scheduledSubregionDelete_notifiesTheLandlord() {
        listener.onScheduledSubregionDeleted(new ScheduledSubregionDeletedEvent(region, Party.personal(LANDLORD)));

        ArgumentCaptor<RealtyNotificationEvent> captor = ArgumentCaptor.forClass(RealtyNotificationEvent.class);
        verify(events, times(1)).fireSync(captor.capture());
        Assertions.assertEquals(List.of(LANDLORD), captor.getValue().getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_SUBREGION_DELETED, captor.getValue().getMessageKey());
    }

    private static AccountMember row(UUID uuid) {
        return new AccountMember(0, uuid, UUID.randomUUID(), Instant.EPOCH);
    }

    private RegionRentedEvent rentedFrom(Party landlord) {
        return new RegionRentedEvent(region, TENANT, landlord, 10.0, 60L);
    }

    @Test
    void rentedFromAnAccountLandlord_notifiesEveryManager() {
        UUID authorizer = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        when(treasury.getAuthorizers(42)).thenReturn(List.of(row(authorizer)));
        when(treasury.getMembers(42)).thenReturn(List.of(row(member)));

        listener.onRegionRented(rentedFrom(Party.account(42, AccountKind.GOVERNMENT)));

        ArgumentCaptor<RealtyNotificationEvent> captor = ArgumentCaptor.forClass(RealtyNotificationEvent.class);
        verify(events, times(1)).fireSync(captor.capture());
        Assertions.assertEquals(Set.of(authorizer, member), Set.copyOf(captor.getValue().getTargets()));
    }

    @Test
    void rentedFromAGroupWithNobodyOnline_firesNothing() {
        when(server.getOnlinePlayers()).thenReturn(List.of());

        Assertions.assertDoesNotThrow(() -> listener.onRegionRented(
                rentedFrom(Party.group("police", 43, AccountKind.GOVERNMENT))));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void rentedFromAnAccountWhoseLookupFails_firesNothingAndDoesNotThrow() {
        when(treasury.getAuthorizers(42)).thenThrow(new IllegalStateException("treasury is down"));

        Assertions.assertDoesNotThrow(() -> listener.onRegionRented(
                rentedFrom(Party.account(42, AccountKind.GOVERNMENT))));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void modificationWithdrawnOnAVacantLease_notifiesNoTenant() {
        LeaseModificationResolvedEvent event = new LeaseModificationResolvedEvent(
                region, "WITHDRAWN", LeaseholdRoles.LANDLORD, Party.personal(LANDLORD), null);

        Assertions.assertDoesNotThrow(() -> listener.onModificationResolved(event));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void leaseExpiredWithAnAccountLandlord_stillNotifiesTheTenant() {
        LeaseExpiredEvent event = new LeaseExpiredEvent(
                region, TENANT, Party.account(42, AccountKind.GOVERNMENT));

        Assertions.assertDoesNotThrow(() -> listener.onLeaseExpired(event));

        ArgumentCaptor<RealtyNotificationEvent> captor = ArgumentCaptor.forClass(RealtyNotificationEvent.class);
        verify(events, times(1)).fireSync(captor.capture());
        Assertions.assertEquals(List.of(TENANT), captor.getValue().getTargets());
    }

    private static String noticeText(RealtyNotificationEvent notice) {
        return PlainText.plain(notice.getMessage());
    }

    private List<RealtyNotificationEvent> notices(int count) {
        ArgumentCaptor<RealtyNotificationEvent> captor = ArgumentCaptor.forClass(RealtyNotificationEvent.class);
        verify(events, times(count)).fireSync(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void outbid_notifiesThePreviousBidder() {
        UUID outbid = UUID.randomUUID();

        listener.onAuctionBidPlaced(new AuctionBidPlacedEvent(region, TENANT, 150, outbid, Instant.EPOCH));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(outbid), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OUTBID, notice.getMessageKey());
    }

    private static final Party.Account FIRM = Party.account(77, AccountKind.BUSINESS);
    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();

    private void firmIsRunByBossAndPartner() {
        when(treasury.getAuthorizers(77)).thenReturn(List.of(row(BOSS), row(PARTNER)));
    }

    private List<UUID> onlyTargets() {
        return notices(1).getFirst().getTargets();
    }

    @Test
    void firmOutbid_tellsItsAuthorizersAndTheBidder_onceEach() {
        firmIsRunByBossAndPartner();

        listener.onAuctionBidPlaced(new AuctionBidPlacedEvent(region, Party.personal(TENANT), TENANT, 150,
                new RealtyBackend.Placed(FIRM, PARTNER), Instant.EPOCH));

        List<UUID> told = onlyTargets();
        Assertions.assertEquals(2, told.size());
        Assertions.assertEquals(Set.of(BOSS, PARTNER), Set.copyOf(told));
    }

    @Test
    void aBidderWhoLeftTheFirm_isStillTold() {
        firmIsRunByBossAndPartner();

        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("gone", null, null, FIRM, TENANT, 250,
                true, false));

        Assertions.assertEquals(Set.of(BOSS, PARTNER, TENANT), Set.copyOf(onlyTargets()));
    }

    @Test
    void whenTreasuryIsDown_theBidderIsStillTold() {
        when(treasury.getAuthorizers(77)).thenThrow(new IllegalStateException("treasury is down"));

        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("gone", null, null, FIRM, TENANT, 250,
                true, false));

        Assertions.assertEquals(List.of(TENANT), onlyTargets());
    }

    @Test
    void firmsOffer_answered_tellsTheFirm() {
        firmIsRunByBossAndPartner();

        listener.onOfferAccepted(new OfferAcceptedEvent(region, LANDLORD, FIRM, TENANT, 10, 11, Instant.EPOCH));
        listener.onOfferRejected(new OfferRejectedEvent(region, LANDLORD, FIRM, TENANT));
        listener.onRefundPaid(new RefundPaidEvent(FIRM, TENANT, 5, "region-1", null, "bid-expired", true));
        listener.onOfferPaymentExpired(new OfferPaymentExpiredEvent("gone", null, null, FIRM, TENANT, 250, true, false));

        for (RealtyNotificationEvent notice : notices(4)) {
            Assertions.assertEquals(Set.of(BOSS, PARTNER, TENANT), Set.copyOf(notice.getTargets()), notice.getMessageKey());
        }
    }

    @Test
    void firmsPlotSold_tellsTheFirm() {
        firmIsRunByBossAndPartner();

        listener.onRegionBought(new RegionBoughtEvent(region, Party.personal(TENANT), TENANT, FIRM, 10, FeeQuote.none(10)));
        listener.onAuctionWonPurchase(new AuctionWonPurchaseEvent(region, Party.personal(TENANT), FIRM, 10, FeeQuote.none(10)));
        listener.onOfferPurchaseCompleted(new OfferPurchaseCompletedEvent(region, Party.personal(TENANT), FIRM, 10, FeeQuote.none(10)));

        for (RealtyNotificationEvent notice : notices(3)) {
            Assertions.assertEquals(Set.of(BOSS, PARTNER), Set.copyOf(notice.getTargets()), notice.getMessageKey());
        }
    }

    @Test
    void cancelledAuction_tellsSomeoneWhoBidTwoWays_once() {
        firmIsRunByBossAndPartner();

        listener.onAuctionCancelled(new AuctionCancelledEvent(region, List.of(
                new RealtyBackend.Placed(Party.personal(PARTNER), PARTNER),
                new RealtyBackend.Placed(FIRM, PARTNER),
                new RealtyBackend.Placed(Party.personal(TENANT), TENANT)), null));

        Assertions.assertEquals(List.of(List.of(PARTNER), List.of(BOSS), List.of(TENANT)),
                notices(3).stream().map(RealtyNotificationEvent::getTargets).toList());
    }

    @Test
    void firstBid_notifiesNobody() {
        listener.onAuctionBidPlaced(new AuctionBidPlacedEvent(region, TENANT, 150, null, Instant.EPOCH));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void cancelledAuction_notifiesEveryBidder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        listener.onAuctionCancelled(new AuctionCancelledEvent(region, null, List.of(first, second)));

        Assertions.assertEquals(List.of(List.of(first), List.of(second)),
                notices(2).stream().map(RealtyNotificationEvent::getTargets).toList());
    }

    @Test
    void wonAuctionPaidOff_notifiesThePreviousTitleholder() {
        listener.onAuctionWonPurchase(new AuctionWonPurchaseEvent(region, TENANT, LANDLORD, 500));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(LANDLORD), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OWNERSHIP_TRANSFERRED, notice.getMessageKey());
    }

    @Test
    void offerPlaced_notifiesTheTitleholder() {
        listener.onOfferPlaced(new OfferPlacedEvent(region, TENANT, LANDLORD, 500));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(LANDLORD), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_PLACED, notice.getMessageKey());
    }

    @Test
    void offerRejected_notifiesTheOfferer() {
        listener.onOfferRejected(new OfferRejectedEvent(region, null, TENANT));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(TENANT), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_REJECTED, notice.getMessageKey());
    }

    @Test
    void bidPaymentExpired_notifiesTheBidderEvenWhenTheRegionIsGone() {
        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("gone", null, null, TENANT, 250, true, false));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(TENANT), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_BID_PAYMENT_EXPIRED_REFUNDED, notice.getMessageKey());
    }

    @Test
    void offerPaymentExpired_notifiesTheOfferer() {
        listener.onOfferPaymentExpired(new OfferPaymentExpiredEvent("region-1", null, region, TENANT, 250, true, false));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(List.of(TENANT), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_PAYMENT_EXPIRED_REFUNDED, notice.getMessageKey());
    }

    @Test
    void paymentExpiredWithAFailedRefund_saysTheRefundIsPending() {
        listener.onOfferPaymentExpired(new OfferPaymentExpiredEvent("region-1", null, region, TENANT, 250, false, false));

        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_REFUND_PENDING, notices(1).getFirst().getMessageKey());
    }

    @Test
    void bidPaymentExpiredWithAFailedRefund_usesTheBidRefundPendingNotice() {
        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("region-1", null, region, TENANT, 250, false,
                false));

        Assertions.assertEquals(MessageKeys.NOTIFICATION_BID_REFUND_PENDING, notices(1).getFirst().getMessageKey());
    }

    @Test
    void paymentExpiredUnderTheOldRules_saysNothingIsRefunded() {
        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("region-1", null, region, TENANT, 0, false,
                true));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_BID_PAYMENT_EXPIRED_OLD_RULES, notice.getMessageKey());
        Assertions.assertTrue(noticeText(notice).contains("went to the seller"), noticeText(notice));
    }

    @Test
    void offerPaymentExpiredUnderTheOldRules_usesTheOfferOldRulesNotice() {
        listener.onOfferPaymentExpired(new OfferPaymentExpiredEvent("region-1", null, region, TENANT, 0, false,
                true));

        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_PAYMENT_EXPIRED_OLD_RULES,
                notices(1).getFirst().getMessageKey());
    }

    @Test
    void paymentExpiredWithNothingPaid_underTheNewRules_saysNothingWasPaid() {
        listener.onAuctionPaymentExpired(new AuctionPaymentExpiredEvent("region-1", null, region, TENANT, 0, false,
                false));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_BID_PAYMENT_EXPIRED_NOTHING_PAID, notice.getMessageKey());
        Assertions.assertTrue(noticeText(notice).contains("You had paid nothing, so nothing is refunded."), noticeText(notice));
        Assertions.assertFalse(noticeText(notice).contains("seller"), noticeText(notice));
    }

    @Test
    void offerPaymentExpiredWithNothingPaid_usesTheOfferNothingPaidNotice() {
        listener.onOfferPaymentExpired(new OfferPaymentExpiredEvent("region-1", null, region, TENANT, 0, false,
                false));

        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_PAYMENT_EXPIRED_NOTHING_PAID,
                notices(1).getFirst().getMessageKey());
    }

    @Test
    void offerAccepted_tellsTheOffererWhatTheyOweAndBy() {
        java.time.LocalDateTime deadline = java.time.LocalDateTime.of(2026, 11, 2, 18, 30);

        listener.onOfferAccepted(new OfferAcceptedEvent(region, LANDLORD, TENANT, 1000, 1050,
                deadline.atZone(java.time.ZoneId.systemDefault()).toInstant()));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_OFFER_ACCEPTED, notice.getMessageKey());
        Assertions.assertTrue(noticeText(notice).contains("1,050") || noticeText(notice).contains("1050"), noticeText(notice));
        Assertions.assertTrue(noticeText(notice).contains("2026"), "the deadline, in the configured format: "
                + noticeText(notice));
    }

    @Test
    void proceedsWithSellerFees_sayTheSalePriceAndWhatWasLeft() {
        listener.onSaleProceedsPaid(new SaleProceedsPaidEvent("region-1", null, Party.personal(LANDLORD), 1000, 970,
                TENANT));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_SALE_PROCEEDS, notice.getMessageKey());
        Assertions.assertTrue(noticeText(notice).contains("region-1 sold for"), noticeText(notice));
        Assertions.assertTrue(noticeText(notice).contains("after fees"), noticeText(notice));
    }

    @Test
    void proceedsWithNoSellerFees_leaveOutAfterFees() {
        listener.onSaleProceedsPaid(new SaleProceedsPaidEvent("region-1", null, Party.personal(LANDLORD), 1000, 1000,
                TENANT));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_SALE_PROCEEDS_NO_FEES, notice.getMessageKey());
        Assertions.assertFalse(noticeText(notice).contains("after fees"), noticeText(notice));
    }

    @Test
    void proceedsOfNothing_tellNobody() {
        listener.onSaleProceedsPaid(new SaleProceedsPaidEvent("region-1", null, Party.personal(LANDLORD), 1000, 0,
                TENANT));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void wonAuctionWithFees_toldOnlyOfTheTransferUntilTheMoneyArrives() {
        FeeQuote quote = new FeeQuote(1000,
                List.of(new FeeLine("agent fee", Party.personal(UUID.randomUUID()), FeeSide.SELLER, 3, 30)),
                1000, 970);

        listener.onAuctionWonPurchase(new AuctionWonPurchaseEvent(region, TENANT, LANDLORD, 1000, quote));

        Assertions.assertEquals(MessageKeys.NOTIFICATION_OWNERSHIP_TRANSFERRED, notices(1).getFirst().getMessageKey());
    }

    @Test
    void proceedsPaidToAPlayer_tellsThatPlayer() {
        listener.onSaleProceedsPaid(new SaleProceedsPaidEvent("region-1", null, Party.personal(LANDLORD), 1000, 970, TENANT));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_SALE_PROCEEDS, notice.getMessageKey());
        Assertions.assertEquals(List.of(LANDLORD), notice.getTargets());
    }

    @Test
    void proceedsPaidToAnAuthorityAccount_tellsItsManagers() {
        UUID authorizer = UUID.randomUUID();
        when(treasury.getAuthorizers(42)).thenReturn(List.of(row(authorizer)));
        when(treasury.getMembers(42)).thenReturn(List.of());

        listener.onSaleProceedsPaid(new SaleProceedsPaidEvent("region-1", null,
                Party.account(42, AccountKind.GOVERNMENT), 1000, 970, TENANT));

        Assertions.assertEquals(List.of(authorizer), notices(1).getFirst().getTargets());
    }

    @Test
    void refundPaidOnARetry_tellsTheBuyer() {
        listener.onRefundPaid(new RefundPaidEvent(TENANT, 250, "region-1", null, "bid-expired", true));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_REFUND_PAID, notice.getMessageKey());
        Assertions.assertEquals(List.of(TENANT), notice.getTargets());
    }

    @Test
    void refundPaidOnTheFirstAttempt_isLeftToTheExpiryNotice() {
        listener.onRefundPaid(new RefundPaidEvent(TENANT, 250, "region-1", null, "bid-expired", false));

        verify(events, never()).fireSync(any(RealtyNotificationEvent.class));
    }

    @Test
    void feePaidToAnAccount_notifiesItsManagers() {
        UUID authorizer = UUID.randomUUID();
        when(treasury.getAuthorizers(42)).thenReturn(List.of(row(authorizer)));
        when(treasury.getMembers(42)).thenReturn(List.of());

        listener.onFeePaid(new FeePaidEvent("region-1", null, "townville-levy",
                Party.account(42, AccountKind.GOVERNMENT), 50, TENANT));

        RealtyNotificationEvent notice = notices(1).getFirst();
        Assertions.assertEquals(MessageKeys.NOTIFICATION_SALE_PAYOUT, notice.getMessageKey());
        Assertions.assertEquals(List.of(authorizer), notice.getTargets());
    }
}

