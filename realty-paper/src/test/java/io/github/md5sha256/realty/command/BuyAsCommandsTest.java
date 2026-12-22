package io.github.md5sha256.realty.command;

import com.google.common.util.concurrent.MoreExecutors;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.FeeQuote;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.RegionBuyEvent;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.command.util.BuyingParty;
import io.github.md5sha256.realty.command.util.OffererFinder;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.entity.FreeholdContractAuctionEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyResolver.Resolution.Resolved;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

/** The buy, bid and offer commands as typed, with and without {@code --as}, standing on the plot. */
class BuyAsCommandsTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID WORLD = UUID.randomUUID();
    private static final String PLOT = "c404";
    private static final Party SELF = Party.personal(STEVE);
    private static final Party.Account ACME = Party.account(7, AccountKind.BUSINESS);
    private static final ActorContext AUTHORIZER = new ActorContext(STEVE, Set.of(ACME), Set.of(ACME), false);

    private final RealtyPaperApi api = Mockito.mock(RealtyPaperApi.class);
    private final ActorContexts actors = Mockito.mock(ActorContexts.class);
    private final PartyResolver resolver = Mockito.mock(PartyResolver.class);
    private final PartyNames partyNames = Mockito.mock(PartyNames.class);
    private final Server server = Mockito.mock(Server.class);
    private final Player steve = Mockito.mock(Player.class);
    private final Source source = Mockito.mock(Source.class);
    private final World world = Mockito.mock(World.class);
    private final CommandManager<Source> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(),
            CommandRegistrationHandler.nullCommandRegistrationHandler()) {
        @Override
        public boolean hasPermission(@NotNull Source sender, @NotNull String permission) {
            return true;
        }
    };
    private WorldGuardRegion region;
    private MockedStatic<WorldGuardRegionResolver> here;

    @BeforeEach
    void setUp() {
        Mockito.when(world.getUID()).thenReturn(WORLD);
        region = new WorldGuardRegion(new ProtectedCuboidRegion(PLOT, BlockVector3.at(0, 0, 0),
                BlockVector3.at(1, 1, 1)), world);
        here = Mockito.mockStatic(WorldGuardRegionResolver.class, Mockito.CALLS_REAL_METHODS);
        here.when(() -> WorldGuardRegionResolver.resolveAtLocation(ArgumentMatchers.any())).thenReturn(region);
        Mockito.doReturn(steve).when(source).source();
        Mockito.when(steve.getUniqueId()).thenReturn(STEVE);
        Mockito.when(partyNames.display(ArgumentMatchers.any(Party.class))).thenAnswer(
                call -> ACME.equals(call.getArgument(0)) ? "Acme Inc." : "Steve");
        Mockito.when(resolver.resolve(new PartyName.Typed(PartyType.BUSINESS, "Acme"), PartyType.ALL, STEVE))
                .thenReturn(new Resolved(ACME, new PartyName.Typed(PartyType.BUSINESS, "Acme")));
        Mockito.when(actors.forRegion(steve, false, region, ACME)).thenReturn(AUTHORIZER);
        Mockito.when(actors.forRegion(steve, false, region, SELF)).thenReturn(AUTHORIZER);
        Mockito.when(actors.forRegion(steve, false, region)).thenReturn(AUTHORIZER);
        Mockito.when(actors.of(ArgumentMatchers.eq(steve), ArgumentMatchers.eq(false), ArgumentMatchers.anyCollection()))
                .thenReturn(AUTHORIZER);
        Mockito.when(actors.forEveryParty(steve)).thenReturn(AUTHORIZER);
        Mockito.when(api.previewFees(ArgumentMatchers.any(), ArgumentMatchers.any(Party.class), ArgumentMatchers.anyDouble()))
                .thenReturn(CompletableFuture.completedFuture(FeeQuote.none(100)));
        Mockito.when(api.listOwnedRegions(ArgumentMatchers.any(Party.class), ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt()))
                .thenReturn(CompletableFuture.completedFuture(new RealtyBackend.SingleCategoryResult(0, List.of())));
        Mockito.when(api.listFees(ArgumentMatchers.any())).thenReturn(CompletableFuture.completedFuture(List.of()));

        ExecutorService direct = MoreExecutors.newDirectExecutorService();
        ExecutorState executors = new ExecutorState(direct, direct, direct);
        MessageContainer messages = ShippedMessages.load();
        AccessNames names = Mockito.mock(AccessNames.class);
        Mockito.when(names.plainName(ACME)).thenReturn("Acme");
        Mockito.when(api.listOfferers(PLOT, WORLD)).thenReturn(CompletableFuture.completedFuture(List.of()));
        BuyingParty buying = new BuyingParty(resolver, actors, SuggestionProvider.noSuggestions(), api, names,
                partyNames, executors, messages);
        AtomicReference<Settings> settings = new AtomicReference<>(Mockito.mock(Settings.class, Mockito.RETURNS_DEEP_STUBS));
        RealtyEventDispatch events = Mockito.mock(RealtyEventDispatch.class);
        Mockito.when(events.fireSync(ArgumentMatchers.any(RegionBuyEvent.class))).thenReturn(true);
        for (CustomCommandBean bean : List.of(
                new BuyCommand(api, buying, executors, messages, events, partyNames),
                new AuctionCommandGroup(api, actors, buying, executors, settings, messages, partyNames),
                new OfferCommandGroup(server, api, actors,
                        new OffererFinder(api, resolver, buying, names, partyNames, executors, messages), buying,
                        executors, messages, partyNames, settings))) {
            bean.commands(manager.commandBuilder("realty")).forEach(manager::command);
        }
    }

    @AfterEach
    void tearDown() {
        here.close();
    }

    private void type(String command) {
        manager.commandExecutor().executeCommand(source, command).join();
    }

    private String lastReply() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        Mockito.verify(steve, Mockito.atLeastOnce()).sendMessage(sent.capture());
        return PlainText.plain(sent.getValue());
    }

    @Test
    void buy_asAnAccount_buysForIt() {
        Mockito.when(api.getFreeholdContract(PLOT, WORLD)).thenReturn(CompletableFuture.completedFuture(null));
        Mockito.when(api.buy(region, AUTHORIZER, ACME, false)).thenReturn(CompletableFuture.completedFuture(
                new RealtyPaperApi.BuyResult.NotForSale(PLOT)));

        type("realty buy --as bus:Acme");

        Mockito.verify(api).buy(region, AUTHORIZER, ACME, false);
    }

    @Test
    void bid_withAsAndNoRegion_bidsForTheAccountOnThePlotHere() {
        Mockito.when(api.performBid(PLOT, WORLD, AUTHORIZER, ACME, 100, false))
                .thenReturn(CompletableFuture.completedFuture(new RealtyBackend.BidResult.NoAuction()));

        type("realty auction bid 100 --as bus:Acme");

        Mockito.verify(api).performBid(PLOT, WORLD, AUTHORIZER, ACME, 100, false);
    }

    @Test
    void offerSend_withAs_offersForTheAccount_andShowsItsFees() {
        Mockito.when(api.placeOffer(PLOT, WORLD, AUTHORIZER, ACME, 100, false)).thenReturn(
                CompletableFuture.completedFuture(new RealtyBackend.OfferResult.Success(null)));

        type("realty offer send 100 --as bus:Acme");

        Mockito.verify(api).previewFees(region, ACME, 100);
    }

    @Test
    void payingAndWithdrawing_withAs_actForTheAccount() {
        Mockito.when(api.payBid(region, AUTHORIZER, ACME, 5)).thenReturn(
                CompletableFuture.completedFuture(new RealtyPaperApi.PayBidResult.NoPaymentRecord(PLOT)));
        Mockito.when(api.payOffer(region, AUTHORIZER, ACME, 5)).thenReturn(
                CompletableFuture.completedFuture(new RealtyPaperApi.PayOfferResult.NoPaymentRecord(PLOT)));
        Mockito.when(api.withdrawOffer(PLOT, WORLD, AUTHORIZER, ACME)).thenReturn(
                CompletableFuture.completedFuture(new RealtyBackend.WithdrawOfferResult.NoOffer()));

        type("realty auction paybid 5 --as bus:Acme");
        Assertions.assertFalse(lastReply().contains("--as"), "the party was named: nothing to hint at");
        type("realty offer pay 5 --as bus:Acme");
        type("realty offer withdraw --as bus:Acme");

        Mockito.verify(api).payBid(region, AUTHORIZER, ACME, 5);
        Mockito.verify(api).payOffer(region, AUTHORIZER, ACME, 5);
        Mockito.verify(api).withdrawOffer(PLOT, WORLD, AUTHORIZER, ACME);
        Mockito.verify(api, Mockito.never()).listActiveAuctions();
        Mockito.verify(api, Mockito.never()).listOfferListings();
    }

    private InboundOfferView offer(Party offerer, boolean accepted) {
        return new InboundOfferView(PLOT, WORLD, ACME, offerer, STEVE, 100, LocalDateTime.of(2026, 12, 20, 0, 0),
                accepted ? 0.0 : null, accepted ? LocalDateTime.of(2026, 12, 27, 0, 0) : null);
    }

    private void listedOffers(InboundOfferView... offers) {
        Mockito.when(api.listOfferListings()).thenReturn(CompletableFuture.completedFuture(List.of(
                new RealtyBackend.OfferListing("elsewhere", WORLD, SELF, null, null, List.of(offer(ACME, true)), null),
                new RealtyBackend.OfferListing(PLOT, WORLD, SELF, null, null, List.of(offers), null))));
    }

    private static final String HINT = "but Acme Inc. does. To act for it, add --as bus:#7.";

    @Test
    void payBid_withoutAs_hintsAtTheAccountWhoseBidIsBeingPaid() {
        FreeholdContractBid bid = Mockito.mock(FreeholdContractBid.class);
        Mockito.when(bid.bidder()).thenReturn(ACME);
        Mockito.when(api.payBid(region, AUTHORIZER, SELF, 5)).thenReturn(
                CompletableFuture.completedFuture(new RealtyPaperApi.PayBidResult.NoPaymentRecord(PLOT)));
        Mockito.when(api.listActiveAuctions()).thenReturn(CompletableFuture.completedFuture(List.of(
                new RealtyBackend.ActiveAuction(PLOT, WORLD, Mockito.mock(FreeholdContractAuctionEntity.class),
                        RealtyBackend.ActiveAuction.Phase.AWAITING_PAYMENT, bid, null, null, 0, null))));

        type("realty auction paybid 5");

        Assertions.assertTrue(lastReply().endsWith(HINT), lastReply());
    }

    @Test
    void payBid_whileBiddingIsStillOpen_hintsAtNobody() {
        FreeholdContractBid bid = Mockito.mock(FreeholdContractBid.class);
        Mockito.when(bid.bidder()).thenReturn(ACME);
        Mockito.when(api.payBid(region, AUTHORIZER, SELF, 5)).thenReturn(
                CompletableFuture.completedFuture(new RealtyPaperApi.PayBidResult.NoPaymentRecord(PLOT)));
        Mockito.when(api.listActiveAuctions()).thenReturn(CompletableFuture.completedFuture(List.of(
                new RealtyBackend.ActiveAuction(PLOT, WORLD, Mockito.mock(FreeholdContractAuctionEntity.class),
                        RealtyBackend.ActiveAuction.Phase.BIDDING, bid, null, null, 0, null))));

        type("realty auction paybid 5");

        Assertions.assertFalse(lastReply().contains("--as"), lastReply());
    }

    @Test
    void payOffer_withoutAs_hintsOnlyAtAnAcceptedOffer_andWithdrawOnlyAtAPendingOne() {
        Mockito.when(api.payOffer(region, AUTHORIZER, SELF, 5)).thenReturn(
                CompletableFuture.completedFuture(new RealtyPaperApi.PayOfferResult.NoPaymentRecord(PLOT)));
        Mockito.when(api.withdrawOffer(PLOT, WORLD, AUTHORIZER, SELF)).thenReturn(
                CompletableFuture.completedFuture(new RealtyBackend.WithdrawOfferResult.NoOffer()));

        listedOffers(offer(ACME, true));
        type("realty offer pay 5");
        Assertions.assertTrue(lastReply().endsWith(HINT), lastReply());
        type("realty offer withdraw");
        Assertions.assertFalse(lastReply().contains("--as"), lastReply());

        listedOffers(offer(ACME, false));
        type("realty offer pay 5");
        Assertions.assertFalse(lastReply().contains("--as"), lastReply());
        type("realty offer withdraw");
        Assertions.assertTrue(lastReply().endsWith(HINT), lastReply());
    }

    @Test
    void acceptAndReject_answerAnAccountsOffer() {
        Mockito.when(api.acceptOffer(PLOT, WORLD, AUTHORIZER, ACME)).thenReturn(
                CompletableFuture.completedFuture(new RealtyBackend.AcceptOfferResult.NoOffer()));
        Mockito.when(api.rejectOffer(PLOT, WORLD, AUTHORIZER, ACME)).thenReturn(
                CompletableFuture.completedFuture(new RealtyBackend.RejectOfferResult.NoOffer()));

        type("realty offer accept bus:Acme");
        Assertions.assertTrue(lastReply().contains("Acme Inc. has not placed an offer"), lastReply());
        type("realty offer reject bus:Acme");
        Assertions.assertTrue(lastReply().contains("Acme Inc. does not have an offer"), lastReply());
    }

    /** Asking whom the sender can see is not safe on the thread the offers arrive on. */
    @Test
    void acceptSuggestions_listThePlayersOnlineBeforeWaitingForTheOffers() {
        Player anna = Mockito.mock(Player.class);
        Mockito.when(anna.getName()).thenReturn("Anna");
        Mockito.when(steve.canSee(anna)).thenReturn(true);
        Mockito.doReturn(List.of(anna)).when(server).getOnlinePlayers();
        CompletableFuture<List<RealtyBackend.Placed>> offers = new CompletableFuture<>();
        Mockito.when(api.listOfferers(PLOT, WORLD)).thenReturn(offers);

        var suggesting = manager.suggestionFactory().suggest(source, "realty offer accept ");
        Mockito.verify(steve).canSee(anna);
        offers.complete(List.of());

        Assertions.assertEquals(List.of("Anna"), suggesting.join().list().stream().map(Suggestion::suggestion).toList());
        Mockito.verify(steve).canSee(anna);
    }

    @Test
    void acceptSuggests_thePartiesWithAnOfferOnThePlotHere() {
        Mockito.when(api.listOfferers(PLOT, WORLD)).thenReturn(CompletableFuture.completedFuture(
                List.of(new RealtyBackend.Placed(ACME, STEVE), new RealtyBackend.Placed(SELF, STEVE))));

        List<String> offered = manager.suggestionFactory().suggestImmediately(source, "realty offer accept ").list()
                .stream().map(suggestion -> suggestion.suggestion()).toList();

        Assertions.assertEquals(List.of("bus:#7", "Steve"), offered);
    }

    @Test
    void outbox_listsTheAccountsOffersToo_andNamesTheAccount() {
        Mockito.when(api.listOutboundOffers(Set.of(SELF, ACME))).thenReturn(CompletableFuture.completedFuture(List.of(
                new OutboundOfferView("one", WORLD, SELF, 1, LocalDateTime.of(2026, 12, 20, 0, 0), null, null),
                new OutboundOfferView("two", WORLD, ACME, 2, LocalDateTime.of(2026, 12, 20, 0, 0), null, null))));

        type("realty offer outbox");

        Assertions.assertTrue(lastReply().contains("You have offered $1.00 for one"), lastReply());
        Assertions.assertTrue(lastReply().contains("Acme Inc. has offered $2.00 for two"), lastReply());
    }

    @Test
    void inbox_listsOffersOnTheAccountsPlots_andNamesTheHolder() {
        LocalDateTime time = LocalDateTime.of(2026, 12, 20, 0, 0);
        Mockito.when(api.listInboundOffers(Set.of(SELF, ACME))).thenReturn(CompletableFuture.completedFuture(List.of(
                new InboundOfferView("one", WORLD, SELF, ACME, STEVE, 1, time, null, null),
                new InboundOfferView("two", WORLD, ACME, SELF, STEVE, 2, time, null, null))));

        type("realty offer inbox");

        Assertions.assertTrue(lastReply().contains("Acme Inc. is offering $1.00 for one"), lastReply());
        Assertions.assertTrue(lastReply().contains("Steve is offering $2.00 for two, held by Acme Inc."), lastReply());
        Assertions.assertFalse(lastReply().contains("held by Steve"), lastReply());
    }
}
