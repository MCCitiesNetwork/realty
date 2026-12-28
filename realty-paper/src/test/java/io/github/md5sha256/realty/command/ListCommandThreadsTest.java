package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * A listing of rented regions reads each lease on a database thread. It must not wait there for
 * another database thread: once every thread holds such a listing, none is left to answer them.
 */
class ListCommandThreadsTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID WORLD = UUID.randomUUID();

    /** One thread, so that a single listing takes the whole pool, as four do on a server. */
    private final ExecutorService database = Executors.newSingleThreadExecutor();
    private final RealtyBackend backend = Mockito.mock(RealtyBackend.class);
    private final RealtyPaperApi api = Mockito.mock(RealtyPaperApi.class);
    private final Player steve = Mockito.mock(Player.class);
    private final Source source = Mockito.mock(Source.class);
    private final CompletableFuture<Component> reply = new CompletableFuture<>();
    private final CommandManager<Source> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(),
            CommandRegistrationHandler.nullCommandRegistrationHandler()) {
        @Override
        public boolean hasPermission(@NotNull Source sender, @NotNull String permission) {
            return true;
        }
    };

    @BeforeEach
    void setUp() {
        Mockito.doReturn(steve).when(source).source();
        Mockito.when(steve.getUniqueId()).thenReturn(STEVE);
        Mockito.when(steve.getName()).thenReturn("Steve");
        Mockito.doAnswer(call -> reply.complete(call.getArgument(0)))
                .when(steve).sendMessage(ArgumentMatchers.any(Component.class));

        List<RealtyRegionEntity> rented = List.of(new RealtyRegionEntity(1, "flat_1", WORLD),
                new RealtyRegionEntity(2, "flat_2", WORLD));
        LeaseholdContractEntity lease = Mockito.mock(LeaseholdContractEntity.class);
        Mockito.when(lease.endDate()).thenReturn(LocalDateTime.now().plusDays(3));
        Mockito.when(backend.getLeaseholdContract(ArgumentMatchers.any(), ArgumentMatchers.eq(WORLD)))
                .thenReturn(lease);
        // As the real API answers: on the database threads.
        Mockito.when(api.getLeaseholdContract(ArgumentMatchers.any(), ArgumentMatchers.eq(WORLD))).thenAnswer(
                ignored -> CompletableFuture.supplyAsync(() -> lease, database));
        Mockito.when(api.listRegions(ArgumentMatchers.any(Party.class), ArgumentMatchers.anyInt(),
                ArgumentMatchers.anyInt())).thenAnswer(ignored -> CompletableFuture.supplyAsync(
                () -> new RealtyBackend.ListResult(0, 0, 0, 2, List.of(), List.of(), List.of(), rented), database));
        Mockito.when(api.listRentedRegions(ArgumentMatchers.any(Party.class), ArgumentMatchers.anyInt(),
                ArgumentMatchers.anyInt())).thenAnswer(ignored -> CompletableFuture.supplyAsync(
                () -> new RealtyBackend.SingleCategoryResult(2, rented), database));

        new ListCommand(api, backend, Mockito.mock(PartyResolver.class), SuggestionProvider.noSuggestions(),
                new ExecutorState(Runnable::run, database, database), ShippedMessages.load(),
                Mockito.mock(PartyNames.class))
                .commands(manager.commandBuilder("realty")).forEach(manager::command);
    }

    @AfterEach
    void tearDown() {
        database.shutdownNow();
    }

    @ParameterizedTest
    @ValueSource(strings = {"realty list", "realty list rented"})
    void rentedRegionsAreListedWithoutASecondDatabaseThread(String command) throws Exception {
        manager.commandExecutor().executeCommand(source, command).get(5, TimeUnit.SECONDS);

        String listing = PlainText.plain(reply.get(5, TimeUnit.SECONDS));

        Assertions.assertTrue(listing.contains("flat_1"), listing);
        Assertions.assertTrue(listing.contains("flat_2"), listing);
        Assertions.assertTrue(listing.contains("2d 23h") || listing.contains("3d"), listing);
    }
}
