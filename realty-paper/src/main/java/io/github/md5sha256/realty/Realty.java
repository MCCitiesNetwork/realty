package io.github.md5sha256.realty;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.ComponentSerializer;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.SimpleDateFormatSerializer;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLifecycleManager;
import com.minecraftcitiesnetwork.pluginInfrastructure.modules.ModuleLoader;
import com.minecraftcitiesnetwork.pluginInfrastructure.util.DateFormatter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.access.AccessSources;
import io.github.md5sha256.realty.access.FirmClosure;
import io.github.md5sha256.realty.access.PlotAccessEditor;
import io.github.md5sha256.realty.access.PlotAccessResolver;
import io.github.md5sha256.realty.access.PlotAccessSync;
import io.github.md5sha256.realty.access.TitleOwners;
import io.github.md5sha256.realty.api.ChunkSignBatcher;
import io.github.md5sha256.realty.api.CurrencyFormatter;
import io.github.md5sha256.realty.api.DatabaseExecutor;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.LevyCatalog;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.PlayerNameService;
import io.github.md5sha256.realty.api.ProfileApplicator;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.RealtyPaperApiImpl;
import io.github.md5sha256.realty.api.RegionProfileService;
import io.github.md5sha256.realty.api.RegionState;
import io.github.md5sha256.realty.api.SignCache;
import io.github.md5sha256.realty.api.SignProfile;
import io.github.md5sha256.realty.api.SignTextApplicator;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.WorldGuardRegionRedefine;
import io.github.md5sha256.realty.api.WorldGuardRegionRemoval;
import io.github.md5sha256.realty.api.WorldGuardRegionRename;
import io.github.md5sha256.realty.api.event.AuctionEndedEvent;
import io.github.md5sha256.realty.api.event.AuctionPaymentExpiredEvent;
import io.github.md5sha256.realty.api.event.OfferPaymentExpiredEvent;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.AgentInviteAcceptCommand;
import io.github.md5sha256.realty.command.AgentInviteCommand;
import io.github.md5sha256.realty.command.AgentInviteRejectCommand;
import io.github.md5sha256.realty.command.AgentInviteWithdrawCommand;
import io.github.md5sha256.realty.command.AgentRemoveCommand;
import io.github.md5sha256.realty.command.AuctionCommandGroup;
import io.github.md5sha256.realty.command.BuyCommand;
import io.github.md5sha256.realty.command.CleanupCommandGroup;
import io.github.md5sha256.realty.command.CreateCommand;
import io.github.md5sha256.realty.command.CustomCommandBean;
import io.github.md5sha256.realty.command.DeleteCommand;
import io.github.md5sha256.realty.command.ExtendCommand;
import io.github.md5sha256.realty.command.FeeCommandGroup;
import io.github.md5sha256.realty.command.GroupCommandGroup;
import io.github.md5sha256.realty.command.HelpCommand;
import io.github.md5sha256.realty.command.HistoryCommand;
import io.github.md5sha256.realty.command.InfoCommand;
import io.github.md5sha256.realty.command.LevyCommandGroup;
import io.github.md5sha256.realty.command.ListCommand;
import io.github.md5sha256.realty.command.ModifyCommandGroup;
import io.github.md5sha256.realty.command.ModuleCommandGroup;
import io.github.md5sha256.realty.command.OfferCommandGroup;
import io.github.md5sha256.realty.command.PlotAccessCommandGroup;
import io.github.md5sha256.realty.command.RedefineCommand;
import io.github.md5sha256.realty.command.RedefineReplies;
import io.github.md5sha256.realty.command.RegisterCommand;
import io.github.md5sha256.realty.command.ReloadCommand;
import io.github.md5sha256.realty.command.RenameCommand;
import io.github.md5sha256.realty.command.RentCommand;
import io.github.md5sha256.realty.command.RentableCommand;
import io.github.md5sha256.realty.command.SchematicCommandGroup;
import io.github.md5sha256.realty.command.SearchCommand;
import io.github.md5sha256.realty.command.SearchDialog;
import io.github.md5sha256.realty.command.SetCommandGroup;
import io.github.md5sha256.realty.command.SignCommand;
import io.github.md5sha256.realty.command.SubregionCommandGroup;
import io.github.md5sha256.realty.command.SubregionDialog;
import io.github.md5sha256.realty.command.SyncCommand;
import io.github.md5sha256.realty.command.TagCommandGroup;
import io.github.md5sha256.realty.command.TeleportCommand;
import io.github.md5sha256.realty.command.TerminateCommand;
import io.github.md5sha256.realty.command.TransferCommand;
import io.github.md5sha256.realty.command.UnrentCommand;
import io.github.md5sha256.realty.command.UnsetCommandGroup;
import io.github.md5sha256.realty.command.VersionCommand;
import io.github.md5sha256.realty.command.util.BuyingParty;
import io.github.md5sha256.realty.command.util.Deadlines;
import io.github.md5sha256.realty.command.util.OffererFinder;
import io.github.md5sha256.realty.command.util.OffererSuggestions;
import io.github.md5sha256.realty.command.util.PartyNameParser;
import io.github.md5sha256.realty.command.util.PartySuggestions;
import io.github.md5sha256.realty.command.util.SafeLocationFinder;
import io.github.md5sha256.realty.command.util.SetRouter;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.RealtyBackendImpl;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.maria.MariaDatabase;
import io.github.md5sha256.realty.economy.BusinessFirmLookup;
import io.github.md5sha256.realty.economy.BusinessFirmStaff;
import io.github.md5sha256.realty.economy.EconomyProvider;
import io.github.md5sha256.realty.economy.FirmLookupRegisteredListener;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.economy.HoldingWatch;
import io.github.md5sha256.realty.economy.PartyWallets;
import io.github.md5sha256.realty.economy.SaleSettlement;
import io.github.md5sha256.realty.economy.TreasuryEconomyProvider;
import io.github.md5sha256.realty.economy.TreasuryHoldingAccount;
import io.github.md5sha256.realty.economy.VaultEconomyProvider;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.fees.ConfiguredLevyCatalog;
import io.github.md5sha256.realty.listener.PropertyTaxListener;
import io.github.md5sha256.realty.listener.RegionNotificationListener;
import io.github.md5sha256.realty.listener.SignInteractionListener;
import io.github.md5sha256.realty.listener.SubregionWandListener;
import io.github.md5sha256.realty.listener.WorldRegistrar;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.notify.PartyNotices;
import io.github.md5sha256.realty.notify.PartyRecipients;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.party.FirmStaff;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.schematic.CaptureCooldown;
import io.github.md5sha256.realty.schematic.CaptureRegistry;
import io.github.md5sha256.realty.schematic.Occlusion;
import io.github.md5sha256.realty.schematic.TickScheduler;
import io.github.md5sha256.realty.settings.ConfigDefaults;
import io.github.md5sha256.realty.settings.ConfigRegionTag;
import io.github.md5sha256.realty.settings.DefaultParties;
import io.github.md5sha256.realty.settings.FeeSettings;
import io.github.md5sha256.realty.settings.GroupedRegionProfile;
import io.github.md5sha256.realty.settings.RealtyTags;
import io.github.md5sha256.realty.settings.RegionProfile;
import io.github.md5sha256.realty.settings.RegionProfileSettings;
import io.github.md5sha256.realty.settings.RegionTagSettings;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.settings.TaxSettings;
import io.github.md5sha256.realty.util.NamebookPlayerNameService;
import io.github.md5sha256.realty.util.NewestWins;
import io.github.md5sha256.realty.util.PartyNames;
import io.github.md5sha256.realty.util.SquirrelIdPlayerNameService;
import io.github.md5sha256.realty.util.SquirrelIdUsernameResolver;
import io.github.md5sha256.realty.util.TreasuryAccountNameService;
import io.github.md5sha256.realty.wand.SubregionWand;
import io.github.md5sha256.realty.wand.SubregionWandManager;
import io.papermc.paper.util.Tick;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.incendo.cloud.Command;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.incendo.cloud.paper.util.sender.PaperSimpleSenderMapper;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.logging.Level;

public final class Realty extends JavaPlugin {

    /** How long a property tax cycle waits for closed firms to pass on their plots. */
    private static final Duration CLOSED_FIRMS_TAX_WAIT = Duration.ofSeconds(60);
    private static final Duration EXECUTOR_STOP_WAIT = Duration.ofSeconds(30);

    private final MessageContainer messageContainer = new MessageContainer();
    private final AtomicReference<Settings> settings = new AtomicReference<>();
    private final AtomicReference<DefaultParties> defaultParties = new AtomicReference<>(DefaultParties.unresolved());
    /**
     * Whether the default parties have been resolved at least once. Until then the Vault escrow
     * player is not known, so the holding account is not watched.
     */
    private volatile boolean defaultPartiesResolved;
    private final AtomicReference<RegionProfileSettings> regionFlagSettings = new AtomicReference<>();
    private final AtomicReference<RealtyTags> realtyTags = new AtomicReference<>();
    private final AtomicReference<TaxSettings> taxSettings = new AtomicReference<>();
    private final AtomicReference<FeeSettings> feeSettings = new AtomicReference<>();
    private final AtomicReference<LevyCatalog> levyCatalog = new AtomicReference<>(LevyCatalog.EMPTY);
    private final NewestWins levyCompiles = new NewestWins();
    private final NewestWins defaultPartyResolutions = new NewestWins();
    /** Whether the first tick has run, when every plugin has enabled. Read and set on the main thread. */
    private boolean firstTickRan;
    private final RegionProfileService regionProfileService = new RegionProfileService(getLogger());
    private final SignCache signCache = new SignCache();
    private EconomyProvider economyProvider;
    /** Where instalments wait until a sale finishes; set once the economy is chosen. */
    private volatile @Nullable HoldingAccount holdingAccount;
    /** Why Treasury's holding account could not be set up, or null when it was or Vault is used. */
    private volatile @Nullable String treasuryHoldingFailure;
    private SaleSettlement settlement;
    /** Treasury's API when Treasury provides the economy, else {@code null}. */
    private @Nullable io.paradaux.treasury.api.TreasuryApi treasury;
    private ActorContexts actorContexts;
    /** Business's firms, through which a party and a suggestion find a firm; {@link FirmLookup#NONE} without them. */
    private FirmLookup firmLookup;
    private PartyResolver partyResolver;
    private PartyNames partyNames;
    private PartyRecipients partyRecipients;
    private PartyNotices partyNotices;
    /** Looks up account names for the query-service module, apart from the database threads. */
    private ExecutorService accountNameExecutor;
    private SquirrelIdUsernameResolver nameResolver;
    private PlayerNameService playerNameService;
    private ExecutorState executorState;
    private DatabaseExecutor databaseExecutor;
    private final CaptureRegistry captureRegistry = new CaptureRegistry();
    /** Shared by the schematic command and the rename, which moves a region's cooldown to its new name. */
    private final CaptureCooldown captureCooldown = new CaptureCooldown(Instant::now);
    private RealtyBackend logic;
    private ProfileApplicator profileApplicator;
    private DatabaseSettings databaseSettings;
    private Database database;
    private SignTextApplicator signTextApplicator;
    private RealtyPaperApiImpl paperApi;
    /** Reads a firm's staff; {@link FirmStaff#NONE} without Treasury. */
    private FirmStaff firmStaff;
    private TitleOwners titleOwners;
    /** {@code null} without Treasury, when no account holds anything. */
    private @Nullable FirmClosure firmClosure;
    private PlotAccessSync plotAccessSync;
    /** Starts {@link #plotAccessSync} every {@code plot-access-sync-seconds}. Guarded by {@code this}. */
    private @Nullable BukkitTask plotAccessTimer;
    private RealtyEventDispatch eventDispatch;
    private ModuleLifecycleManager<Realty> moduleManager;
    private boolean failedLoad = false;

    private static @NotNull PermissionDefault toBukkitPermission(@NotNull ConfigRegionTag tag) {
        if (tag.permission() == null) {
            throw new IllegalArgumentException("tag has a null permission");
        }
        return switch (tag.permission().permissionDefault()) {
            case OP -> PermissionDefault.OP;
            case TRUE -> PermissionDefault.TRUE;
            case FALSE -> PermissionDefault.FALSE;
        };
    }

    @NotNull
    public Database database() {
        return Objects.requireNonNull(this.database, "Database not initialized!");
    }

    public RealtyBackend logic() {
        return this.logic;
    }

    public Settings settings() {
        return this.settings.get();
    }

    public DefaultParties defaultParties() {
        return this.defaultParties.get();
    }

    public ExecutorState executorState() {
        return this.executorState;
    }

    public RealtyPaperApi paperApi() {
        return this.paperApi;
    }

    public RegionProfileSettings regionFlagSettings() {
        return this.regionFlagSettings.get();
    }

    public RealtyTags realtyTags() {
        return this.realtyTags.get();
    }

    public TaxSettings taxSettings() {
        return this.taxSettings.get();
    }

    /** The compiled sale levies; empty until the party resolver exists and the compile ran. */
    public LevyCatalog levyCatalog() {
        return this.levyCatalog.get();
    }

    @Override
    public void onLoad() {
        try {
            initDataFolder();
            // Every operator-editable config gets a reference copy under defaults/, rewritten on
            // every load so it always shows what a current, fully-populated file looks like. The
            // live files themselves are seeded once by copyDefaultsYaml and then left alone, so
            // this is the only way an operator can see what an upgrade added.
            copyResourceTemplate("messages.yml", "defaults/default-messages.yml");
            copyResourceTemplate("settings.yml", "defaults/default-settings.yml");
            copyResourceTemplate("profiles.yml", "defaults/default-profiles.yml");
            copyResourceTemplate("taxes.yml", "defaults/default-taxes.yml");
            copyResourceTemplate("fees.yml", "defaults/default-fees.yml");
            copyResourceTemplate("database.yml", "defaults/default-database.yml");
            copyResourceTemplate("region-tags.yml", "defaults/default-region-tags.yml");
            reloadMessages();
            this.databaseSettings = loadDatabaseSettings();
            this.settings.set(loadSettings());
            this.regionFlagSettings.set(loadRegionFlagSettings());
            this.realtyTags.set(new RealtyTags(loadRegionTagSettings()));
            this.taxSettings.set(loadTaxSettings());
            this.feeSettings.set(loadFeeSettings());
            registerTagPermissions(this.realtyTags.get());
            configureRegionFlagService(this.regionFlagSettings.get());

            if (this.databaseSettings.url().isEmpty()) {
                getLogger().severe("Database url is empty!");
                getServer().getPluginManager().disablePlugin(this);
            }
        } catch (IOException ex) {
            ex.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            failedLoad = true;
        }
    }

    @Override
    public void onEnable() {
        if (failedLoad) {
            getLogger().severe("Failed to initialize plugin, check earlier logs");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // Plugin startup logic
        ClassLoader pluginClassLoader = getClass().getClassLoader();
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable);
            thread.setContextClassLoader(pluginClassLoader);
            return thread;
        };
        this.databaseExecutor = new DatabaseExecutor(4, threadFactory);
        this.executorState = new ExecutorState(getServer().getScheduler()
                .getMainThreadExecutor(this),
                this.databaseExecutor,
                Executors.newThreadPerTaskExecutor(threadFactory));
        this.accountNameExecutor = TreasuryAccountNameService.newExecutor(threadFactory);
        try {
            this.nameResolver = new SquirrelIdUsernameResolver(
                    new File(getDataFolder(), "profiles.sqlite"),
                    this.executorState.networkExec(),
                    getServer());
            this.playerNameService = resolvePlayerNameService(this.nameResolver);
        } catch (IOException ex) {
            getLogger().severe("Failed to initialize profile cache!");
            ex.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        MariaDatabase mariaDatabase = new MariaDatabase(this.databaseSettings, getLogger());
        this.database = mariaDatabase;
        try {
            mariaDatabase.initializeSchema(Path.of("sql/migrations"));
        } catch (IOException | SQLException ex) {
            getLogger().severe("Schema migration failed!");
            ex.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // A player resolves to their username, any other party through PartyNames, which is built
        // once the economy is known.
        this.logic = new RealtyBackendImpl(mariaDatabase,
                party -> party instanceof Party.Personal personal
                        ? this.playerNameService.nameOf(personal.playerUuid())
                                .thenApply(name -> name.orElse(personal.playerUuid().toString()))
                        : CompletableFuture.completedFuture(this.partyNames.display(party)),
                dateTime -> DateFormatter.format(this.settings.get().dateFormat(), dateTime),
                () -> this.settings.get().offerPaymentDurationSeconds(),
                this.levyCatalog::get,
                // Read on each use: on Vault the escrow player resolves after startup and on reload,
                // and Treasury's account can be archived at any time. Treasury's answer is cached
                // for a few seconds, and this is asked off the main thread.
                () -> this.holdingAccount != null
                        && this.holdingAccount.usable() instanceof HoldingAccount.Usable,
                getLogger());
        EconomyProvider economyProvider = resolveEconomyProvider();
        this.economyProvider = economyProvider;
        if (economyProvider == null) {
            getLogger().severe("No economy found (neither Treasury nor Vault), plugin will now disable!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        this.holdingAccount = createHoldingAccount();
        this.actorContexts = new ActorContexts(this.treasury, resolveVaultPermission(), this.settings, this.logic);
        boolean firmsSupported = this.treasury != null && BusinessFirmLookup.isSupported(getLogger());
        this.firmLookup = firmsSupported ? new BusinessFirmLookup(getServer()) : FirmLookup.NONE;
        this.partyResolver = new PartyResolver(getServer(), this.treasury, this.logic, this.firmLookup,
                this.holdingAccount);
        this.partyNames = new PartyNames(getServer(), this.treasury, Clock.systemUTC());
        compileLevyCatalog(true);
        if (firmsSupported) {
            // Business soft-depends on Realty, so it registers the lookup that a firm named by its
            // name is found through only after Realty enables, and again when it is reloaded.
            getServer().getPluginManager().registerEvents(
                    new FirmLookupRegisteredListener(this::onFirmLookupRegistered), this);
        }
        // On the first tick, every plugin has enabled.
        getServer().getScheduler().runTask(this, this::onFirstTick);
        SafeLocationFinder safeLocationFinder = new SafeLocationFinder();
        this.signTextApplicator = new SignTextApplicator(
                this.regionProfileService, this.logic, this.database, this.signCache, getLogger());
        this.profileApplicator = new ProfileApplicator(
                this, this.regionProfileService, this.executorState, this.logic,
                this.signTextApplicator, this.signCache);
        this.profileApplicator.applyAll(this.settings.get().profileReapplyPerTick());
        getServer().getPluginManager().registerEvents(
                new SignInteractionListener(this.database, this.logic,
                        this.regionProfileService, this.executorState, this.signCache,
                        new ChunkSignBatcher(this.signTextApplicator, this.executorState.mainThreadExec(),
                                this.executorState.dbExec()),
                        this.messageContainer), this);
        WorldRegistrar worldRegistrar = new WorldRegistrar(this.database, this.executorState.dbExec(), getLogger());
        getServer().getPluginManager().registerEvents(worldRegistrar, this);
        worldRegistrar.syncLoadedWorlds(getServer().getWorlds());
        if (getServer().getPluginManager().isPluginEnabled("Treasury")) {
            registerTreasuryTaxProvider();
        }
        this.eventDispatch = new RealtyEventDispatch(
                getServer(),
                this.executorState.mainThreadExec(),
                task -> getServer().getScheduler().runTaskAsynchronously(this, task));
        this.settlement = new SaleSettlement(economyProvider, this.logic, this.holdingAccount, this.eventDispatch,
                getLogger());
        RegionContainer regionContainer = WorldGuard.getInstance().getPlatform().getRegionContainer();
        WorldGuardRegionRemoval worldGuardRegionRemoval = new WorldGuardRegionRemoval(
                regionContainer, this.regionProfileService, getLogger());
        this.titleOwners = new TitleOwners(this.treasury);
        this.firmStaff = this.treasury != null ? new BusinessFirmStaff(getServer()) : FirmStaff.NONE;
        this.paperApi = new RealtyPaperApiImpl(
                getServer(), this.logic, economyProvider, this.executorState, this.database,
                this.regionProfileService, this.signTextApplicator, this.signCache,
                () -> this.settings.get().terminationNoticeSeconds(),
                () -> this.settings.get().subregionMinVolume(), safeLocationFinder,
                this.playerNameService,
                new TreasuryAccountNameService(this.treasury, this.firmStaff, this.accountNameExecutor, Clock.systemUTC()),
                this.actorContexts, this.titleOwners, this.eventDispatch, this.holdingAccount, this.settlement,
                worldGuardRegionRemoval,
                regionContainer,
                new WorldGuardRegionRename(regionContainer, getLogger()),
                new WorldGuardRegionRedefine(regionContainer, getLogger()),
                this.captureRegistry, this.captureCooldown, getLogger());
        this.firmClosure = this.treasury == null ? null : new FirmClosure(this.logic, this.treasury, this.firmStaff,
                (worldId, regionId) -> WorldGuardRegionResolver.resolve(getServer(), worldId, regionId),
                this.paperApi, this.paperApi::redrawFromStore, this.partyNames::accountName, this.messageContainer,
                this.eventDispatch::fireSync, this.executorState.dbExec(), this.executorState.mainThreadExec(),
                getLogger());
        this.plotAccessSync = new PlotAccessSync(this.logic, this::passOnClosedFirms,
                () -> new AccessSources(this.titleOwners, this.firmStaff),
                (worldId, regionId) -> WorldGuardRegionResolver.resolve(getServer(), worldId, regionId),
                this.paperApi, this.executorState.dbExec(), this.executorState.mainThreadExec(),
                () -> this.settings.get().profileReapplyPerTick(), getLogger());
        reportStuckSalePayments();
        this.moduleManager = new ModuleLifecycleManager<>(this,
                new ModuleLoader(getDataFolder().toPath().resolve("modules")),
                Realty.class.getName(),
                getLogger());
        this.partyRecipients = new PartyRecipients(getServer(), this.treasury, resolveVaultPermission(), this.settings);
        this.partyNotices = new PartyNotices(this.eventDispatch, this.partyRecipients, this.partyNames,
                this.messageContainer, this.executorState, getLogger());
        scheduleTasks();
        // Once, on the first tick: after every plugin has enabled, so WorldEdit has its
        // block data, and before any player can run a capture. The capture's encode asks
        // what each block hides from a database thread, and must find the answers there.
        getServer().getScheduler().runTask(this, Occlusion::learnEveryMaterial);
        registerCommands(this.paperApi,
                this.executorState,
                this.messageContainer,
                safeLocationFinder);
        getServer().getServicesManager()
                .register(RealtyBackend.class, this.logic, this, ServicePriority.Normal);
        getServer().getServicesManager()
                .register(RealtyPaperApi.class, this.paperApi, this, ServicePriority.Normal);
        getServer().getServicesManager()
                .register(PlayerNameService.class, this.playerNameService, this, ServicePriority.Normal);
        warnOrphanedTags();
        // Modules start last so that everything they might reach for — the API services, commands
        // and listeners — is already in place.
        startModules();
        getLogger().info("Plugin enabled successfully");
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
        // Before anything else: a capture still running would hold a scheduled task
        // against a disabled plugin and deliver a partial clipboard into a closing
        // database. A half-region schematic is worse than none -- nothing downstream
        // could tell the difference.
        this.captureRegistry.cancelAll();
        if (this.moduleManager != null) {
            // Shut modules down first: they may still be using the executors and database below.
            this.moduleManager.stop();
        }
        if (this.profileApplicator != null) {
            this.profileApplicator.cancel();
        }
        if (this.executorState != null) {
            stopExecutors();
        }
        if (this.accountNameExecutor != null) {
            // Not waited for: it only reads names, through Treasury's and Business's own connections.
            this.accountNameExecutor.shutdownNow();
        }
        if (this.database != null) {
            try {
                this.database.close();
            } catch (IOException ex) {
                getLogger().severe("Failed to close database connection pool: " + ex.getMessage());
            }
        }
        getLogger().info("Plugin disabled successfully");
    }

    /**
     * Lets the database finish what follows a payment, then undoes what was stored for a payment that
     * never started. The main thread runs nothing more for this plugin, so no payment can start now.
     */
    private void stopExecutors() {
        ExecutorService networkService = this.executorState.networkExec();
        networkService.shutdownNow();
        boolean interrupted = false;
        try {
            if (!this.databaseExecutor.stop(EXECUTOR_STOP_WAIT)) {
                getLogger().severe("Failed to await database threadpool shutdown!");
            }
            if (!networkService.awaitTermination(EXECUTOR_STOP_WAIT.toSeconds(), TimeUnit.SECONDS)) {
                getLogger().severe("Failed to await network threadpool shutdown!");
            }
        } catch (InterruptedException ex) {
            this.databaseExecutor.shutdownNow();
            interrupted = true;
            getLogger().log(Level.SEVERE, "Interrupted while waiting for the threadpools to shut down", ex);
        }
        if (this.paperApi != null) {
            this.paperApi.undoUnpaidReservations();
        }
        if (interrupted) {
            // Only now: an interrupted thread cannot take a database connection for the undo.
            Thread.currentThread().interrupt();
        }
    }

    private void registerTreasuryTaxProvider() {
        var treasuryRegistration = getServer().getServicesManager()
                .getRegistration(io.paradaux.treasury.api.TreasuryApi.class);
        if (treasuryRegistration != null) {
            getServer().getPluginManager().registerEvents(
                    new PropertyTaxListener(this.database, treasuryRegistration.getProvider(),
                            this.taxSettings, this::passOnClosedFirms, CLOSED_FIRMS_TAX_WAIT,
                            name -> this.partyResolver.resolve(name, PartyType.ALL, null), getLogger()), this);
            getLogger().info("Registered property tax listener (daily cycle)");
        }
    }

    private @Nullable EconomyProvider resolveEconomyProvider() {
        if (getServer().getPluginManager().isPluginEnabled("Treasury")) {
            var registration = getServer().getServicesManager()
                    .getRegistration(io.paradaux.treasury.api.TreasuryApi.class);
            if (registration != null) {
                getLogger().info("Detected Treasury, using Treasury as the economy provider (full ledger support)");
                var treasury = registration.getProvider();
                this.treasury = treasury;
                return new TreasuryEconomyProvider(treasury, new PartyWallets(treasury));
            }
            getLogger().warning("Treasury plugin is loaded but TreasuryApi service is not registered; falling back to Vault");
        }
        var registration = getServer().getServicesManager().getRegistration(Economy.class);
        if (registration != null) {
            getLogger().info("Using Vault as the economy provider");
            return new VaultEconomyProvider(getServer(), registration.getProvider());
        }
        return null;
    }

    /**
     * Namebook's lookup when Namebook is installed, otherwise Realty's own over {@code resolver}.
     * Namebook's types are named only in {@link NamebookPlayerNameService}, which is loaded only
     * after the check, and a {@link LinkageError} means an installed Namebook whose API does not
     * match the one Realty was built against.
     */
    private @NotNull PlayerNameService resolvePlayerNameService(@NotNull SquirrelIdUsernameResolver resolver) {
        if (getServer().getPluginManager().isPluginEnabled("Namebook")) {
            try {
                PlayerNameService namebook = NamebookPlayerNameService.find(getServer().getServicesManager());
                if (namebook != null) {
                    getLogger().info("Detected Namebook, using Namebook for player names");
                    return namebook;
                }
                getLogger().warning("Namebook is loaded but its service is not registered; using Realty's own name lookup");
            } catch (LinkageError ex) {
                getLogger().warning("Namebook is installed but its API could not be loaded (" + ex
                        + "); using Realty's own name lookup");
            }
        }
        return new SquirrelIdPlayerNameService(resolver);
    }

    /**
     * Vault's permission service, which tells which players are in a group party. It may be absent,
     * and then no group party is managed by anyone.
     */
    private @Nullable net.milkbowl.vault.permission.Permission resolveVaultPermission() {
        if (!getServer().getPluginManager().isPluginEnabled("Vault")) {
            getLogger().warning("Vault is not installed; no player can act for a group party");
            return null;
        }
        var registration = getServer().getServicesManager()
                .getRegistration(net.milkbowl.vault.permission.Permission.class);
        if (registration == null) {
            getLogger().warning("Vault has no permission service; no player can act for a group party");
            return null;
        }
        return registration.getProvider();
    }

    private void scheduleTasks() {
        BukkitScheduler scheduler = getServer().getScheduler();
        long intervalTicks = Tick.tick().fromDuration(Duration.ofMinutes(1));
        HoldingWatch holdingWatch = new HoldingWatch(this.holdingAccount, this.logic, getLogger());
        scheduler.runTaskTimerAsynchronously(this, () -> {
            if (this.logic == null) {
                return;
            }
            // First, so that no payment expires while nobody can pay into the holding account. Not
            // before the default parties resolve: until then a Vault escrow player looks unset.
            // Expiry still skips new-rules payments meanwhile, as holding reads as unavailable.
            if (this.defaultPartiesResolved) {
                holdingWatch.check();
            }
            List<RealtyBackend.ExpiredBiddingAuction> endedAuctions = this.logic.clearExpiredBiddingAuctions();
            if (!endedAuctions.isEmpty()) {
                // Resolve WorldGuard regions and fire notifications/post-events on the main thread.
                scheduler.runTask(this, () -> {
                    for (RealtyBackend.ExpiredBiddingAuction auction : endedAuctions) {
                        WorldGuardRegion wgRegion = WorldGuardRegionResolver.resolve(getServer(), auction.worldId(), auction.worldGuardRegionId());
                        RealtyBackend.Placed winner = auction.winner();
                        if (winner != null) {
                            this.partyNotices.toPlaced(List.of(winner), wgRegion,
                                    MessageKeys.NOTIFICATION_AUCTION_WON,
                                    this.messageContainer.messageFor(MessageKeys.NOTIFICATION_AUCTION_WON,
                                            Placeholder.unparsed("region", auction.worldGuardRegionId()),
                                            Placeholder.unparsed("total", CurrencyFormatter.format(auction.totalDue())),
                                            Placeholder.unparsed("price", CurrencyFormatter.format(auction.price())),
                                            Deadlines.placeholder(this.messageContainer,
                                                    this.settings.get().dateFormat(), auction.paymentDeadline())));
                        } else {
                            this.eventDispatch.fireSync(new RealtyNotificationEvent(
                                    List.of(auction.auctioneerId()),
                                    MessageKeys.NOTIFICATION_AUCTION_ENDED_NO_BIDS,
                                    this.messageContainer.messageFor(MessageKeys.NOTIFICATION_AUCTION_ENDED_NO_BIDS,
                                            Placeholder.unparsed("region", auction.worldGuardRegionId())),
                                    wgRegion));
                        }
                        if (wgRegion != null) {
                            this.eventDispatch.fireSync(new AuctionEndedEvent(
                                    wgRegion, winner == null ? null : winner.party(),
                                    winner == null ? null : winner.placedBy(), auction.auctioneerId()));
                        }
                        // Bidding has closed, which flags and signs can show.
                        this.paperApi.redrawFromStore(auction.worldGuardRegionId(), auction.worldId());
                    }
                });
            }
            // Each expiry recorded its refund with the expiry itself. It is tried here at once, off
            // the main thread, and its event fired there; a failure is retried like any refund.
            for (RealtyBackend.ExpiredBidPayment payment : this.logic.clearExpiredBidPayments()) {
                SaleSettlement.ExpiryRefund refund = settleExpiry(payment.refundId(), payment.bidder(),
                        payment.refundAmount(), payment.regionId(), payment.worldId(), "bid-expired");
                scheduler.runTask(this, () -> this.eventDispatch.fireSync(new AuctionPaymentExpiredEvent(
                        payment.regionId(), payment.worldId(),
                        WorldGuardRegionResolver.resolve(getServer(), payment.worldId(), payment.regionId()),
                        payment.bidder().party(), payment.bidder().placedBy(), refund.amount(), refund.paid(),
                        payment.oldRules())));
                // With no runner-up left the auction has ended, which flags and signs can show.
                this.paperApi.redrawFromStore(payment.regionId(), payment.worldId());
            }
            for (RealtyBackend.ExpiredOfferPayment payment : this.logic.clearExpiredOfferPayments()) {
                SaleSettlement.ExpiryRefund refund = settleExpiry(payment.refundId(), payment.offerer(),
                        payment.refundAmount(), payment.regionId(), payment.worldId(), "offer-expired");
                scheduler.runTask(this, () -> this.eventDispatch.fireSync(new OfferPaymentExpiredEvent(
                        payment.regionId(), payment.worldId(),
                        WorldGuardRegionResolver.resolve(getServer(), payment.worldId(), payment.regionId()),
                        payment.offerer().party(), payment.offerer().placedBy(), refund.amount(), refund.paid(),
                        payment.oldRules())));
            }
            // Sales paid in full whose finalize failed or never ran, then the payouts of completed
            // sales and refunds that failed before. Each is cheap when nothing is due.
            this.paperApi.finishPendingSales();
            this.settlement.payOutDue();
            this.settlement.retryRefunds();
            try {
                this.settlement.reportStuckInstalments();
            } catch (RuntimeException ex) {
                getLogger().log(Level.WARNING, "Could not check for stuck instalments", ex);
            }
            // Each ended lease, and each swept subregion, finishes in its turn on its region, so a rename
            // or redefine running on it finishes first. Their notifications follow from their events.
            this.logic.clearExpiredLeaseholds().forEach(this.paperApi::releaseExpiredLease);
            this.logic.clearTerminatedLeaseholds().forEach(this.paperApi::releaseTerminatedLease);
            // After the terminations above: a subregion marked for deletion goes once its lease has ended.
            this.logic.deleteMarkedVacantLeaseholds().forEach(this.paperApi::removeSweptSubregion);
        }, intervalTicks, intervalTicks);
    }

    private void initDataFolder() throws IOException {
        File dataFolder = getDataFolder();
        if (!dataFolder.isDirectory()) {
            Files.createDirectory(dataFolder.toPath());
        }
        File defaultsFolder = new File(dataFolder, "defaults");
        if (!defaultsFolder.isDirectory()) {
            Files.createDirectory(defaultsFolder.toPath());
        }
    }

    private Settings loadSettings() throws IOException {
        // Each key of settings.yml is one setting, which the defaults must not add keys inside.
        ConfigurationNode settingsRoot = copyDefaultsYaml("settings", ConfigDefaults::mergeTopLevelKeys);
        warnRemovedUuidKeys(settingsRoot);
        return settingsRoot.get(Settings.class);
    }

    /**
     * The {@code default-*-uuid} keys are no longer read; an upgraded file still holds them, and
     * the operator would otherwise believe they still apply.
     */
    private void warnRemovedUuidKeys(@NotNull ConfigurationNode settingsRoot) {
        for (Object key : settingsRoot.childrenMap().keySet()) {
            String name = String.valueOf(key);
            if (name.startsWith("default-") && name.endsWith("-uuid")) {
                getLogger().warning("settings.yml still has '" + name + "', which is no longer read. "
                        + "Use default-freehold-authority, default-leasehold-landlord and "
                        + "default-freehold-titleholder instead, and delete '" + name + "'.");
            }
        }
    }

    /** The default parties, or none when resolving them fails, which is logged. */
    private @NotNull DefaultParties resolveOrUnresolved(@NotNull Settings current, @NotNull PartyResolver resolver) {
        try {
            return DefaultParties.resolve(current, resolver);
        } catch (RuntimeException ex) {
            getLogger().log(Level.SEVERE, "Failed to resolve the default parties", ex);
            return DefaultParties.unresolved();
        }
    }

    /**
     * Resolves the default parties in the background, because a name or an account is looked up
     * in Treasury and the database. Until it finishes, the commands that need a default refuse.
     */
    private void resolveDefaultParties() {
        Settings current = this.settings.get();
        PartyResolver resolver = this.partyResolver;
        long ticket = this.defaultPartyResolutions.start();
        this.executorState.dbExec().execute(() -> {
            DefaultParties resolved = resolveOrUnresolved(current, resolver);
            Optional<DefaultParties> previous = this.defaultPartyResolutions.applyIfNewest(ticket, () -> {
                this.defaultPartiesResolved = true;
                return this.defaultParties.getAndSet(resolved);
            });
            if (previous.isEmpty()) {
                return;
            }
            resolved.errors().forEach(error -> getLogger().severe(error));
            resolved.warnings().forEach(getLogger()::warning);
            warnIfEscrowChanged(previous.get(), resolved);
            warnIfNoHoldingAccount();
        });
    }

    /**
     * On Vault the escrow player is the holding account. Money it already holds stays in that
     * player's account when another is named, and later payouts and refunds come from the new one.
     */
    private void warnIfEscrowChanged(@NotNull DefaultParties previous, @NotNull DefaultParties resolved) {
        if (this.treasury != null || previous.escrow() == null
                || java.util.Objects.equals(previous.escrow(), resolved.escrow())) {
            return;
        }
        try {
            if (this.logic.holdsSaleMoney()) {
                getLogger().warning("The escrow player changed from " + previous.escrow() + " to "
                        + resolved.escrow() + " while sales are holding money. The money already held stays with "
                        + previous.escrow() + "; move it to the new escrow player by hand, or payouts and"
                        + " refunds from the new one may fail.");
            }
        } catch (RuntimeException ex) {
            getLogger().log(Level.WARNING, "Could not check whether the previous escrow player holds sale money", ex);
        }
    }

    /**
     * The holding account: Realty's Treasury SYSTEM account, or on Vault the {@code escrow} player.
     * Treasury's is found or created here, which does Treasury I/O once at startup.
     */
    private @NotNull HoldingAccount createHoldingAccount() {
        if (this.treasury == null) {
            return HoldingAccount.vault(this::defaultParties);
        }
        try {
            return TreasuryHoldingAccount.create(this.treasury, getLogger());
        } catch (RuntimeException ex) {
            this.treasuryHoldingFailure = ex.getMessage() != null ? ex.getMessage() : ex.toString();
            getLogger().log(Level.SEVERE, "Could not find or create Realty's Treasury holding account", ex);
            return HoldingAccount.none("it could not be set up in Treasury (" + this.treasuryHoldingFailure + ")");
        }
    }

    private void warnIfNoHoldingAccount() {
        HoldingAccount holding = this.holdingAccount;
        if (holding == null || holding.party().isPresent()) {
            return;
        }
        String treasuryFailure = this.treasuryHoldingFailure;
        if (this.treasury != null) {
            getLogger().warning("Could not set up Realty's Treasury holding account: "
                    + (treasuryFailure != null ? treasuryFailure : "unknown reason")
                    + ". Auctions will not move to payment and offers cannot be accepted.");
        } else {
            getLogger().warning("No holding account: on Vault, set 'escrow' in settings.yml. Auctions will not move"
                    + " to payment and offers cannot be accepted until it is set.");
        }
    }

    /**
     * Tries an expiry's refund at once. A failure here, even an unexpected one, leaves the refund
     * row pending for the next run, and the event says it was not paid.
     */
    private @NotNull SaleSettlement.ExpiryRefund settleExpiry(@Nullable Integer refundId,
                                                              @NotNull RealtyBackend.Placed buyer,
                                                              double amount, @NotNull String regionName,
                                                              @Nullable UUID worldId, @NotNull String reason) {
        try {
            return this.settlement.settleExpiry(refundId, buyer, amount, regionName, worldId, reason);
        } catch (RuntimeException ex) {
            // The refund row was written with the expiry. If the failure came before its claim, it is
            // still pending and is retried; after it, the row stays claimed and is never retried.
            getLogger().log(Level.SEVERE, "Settling refund #" + refundId + " of " + CurrencyFormatter.format(amount)
                    + " to " + buyer.party() + " for " + regionName + " failed. If it was already claimed it is stuck"
                    + " as 'paying' and needs an admin (it is listed at the next startup); otherwise it is tried"
                    + " again.", ex);
            return new SaleSettlement.ExpiryRefund(refundId == null ? 0 : amount, false);
        }
    }

    /** Once at startup, off the main thread: payments a crash left half done, for an admin. */
    private void reportStuckSalePayments() {
        SaleSettlement current = this.settlement;
        this.executorState.dbExec().execute(() -> {
            try {
                current.reportStuck();
            } catch (RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Could not check for sale payments left half done", ex);
            }
        });
    }

    /**
     * Compiles the levies of fees.yml. At startup it runs at once, so that no sale can lock its
     * fees, on the scheduler or by a command, before the levies are known. Otherwise it runs in the
     * background, because a recipient is looked up in Treasury and the database. A compile that
     * fails keeps the catalog in use: none at startup, the previous one on a reload. Only the
     * newest compile's catalog is kept.
     *
     * <p>A compile at startup reports nothing: a firm recipient is found only once the Business
     * plugin, which enables after Realty, registers its lookup, so it would be reported as missing.
     * The first tick compiles again in the background and reports, as every later compile does.</p>
     *
     * @param startup whether to compile on this thread and report nothing, as before the first tick;
     *                otherwise the compile runs in the background and logs what is wrong with
     *                fees.yml and the levy choices it drops
     */
    private void compileLevyCatalog(boolean startup) {
        FeeSettings current = this.feeSettings.get();
        PartyResolver resolver = this.partyResolver;
        long ticket = this.levyCompiles.start();
        Runnable compile = () -> {
            ConfiguredLevyCatalog.Compiled compiled;
            try {
                compiled = ConfiguredLevyCatalog.compile(current, resolver);
            } catch (RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Failed to compile the levies of fees.yml; the levies in use"
                        + " are kept", ex);
                return;
            }
            boolean newest = this.levyCompiles.applyIfNewest(ticket, () -> {
                this.levyCatalog.set(compiled.catalog());
                return compiled;
            }).isPresent();
            if (newest && !startup) {
                reportLevies(compiled);
            }
        };
        if (startup) {
            compile.run();
        } else {
            this.executorState.dbExec().execute(compile);
        }
    }

    /** Logs what is wrong with a compile. Reads the database. */
    private void reportLevies(@NotNull ConfiguredLevyCatalog.Compiled compiled) {
        compiled.errors().forEach(getLogger()::severe);
        compiled.warnings().forEach(getLogger()::warning);
        warnMissingLevyChoices(compiled.catalog());
    }

    /** Every plugin has enabled by the first tick, so a firm recipient or default party can be found. */
    private void onFirstTick() {
        this.firstTickRan = true;
        reresolveParties();
        // Not before now: Business enables after Realty.
        syncPlotAccess();
        restartPlotAccessTimer();
    }

    private @NotNull CompletableFuture<Void> passOnClosedFirms() {
        FirmClosure closure = this.firmClosure;
        return closure == null ? CompletableFuture.completedFuture(null) : closure.passOn();
    }

    private void syncPlotAccess() {
        this.plotAccessSync.run().exceptionally(ex -> {
            getLogger().log(Level.WARNING, "Could not sync who may build on each plot; it will be tried again", ex);
            return null;
        });
    }

    /** Starts the timer, or restarts it when the interval may have changed. */
    private synchronized void restartPlotAccessTimer() {
        if (this.plotAccessTimer != null) {
            this.plotAccessTimer.cancel();
        }
        long ticks = Tick.tick().fromDuration(Duration.ofSeconds(this.settings.get().plotAccessSyncSeconds()));
        this.plotAccessTimer = getServer().getScheduler().runTaskTimer(this, this::syncPlotAccess, ticks, ticks);
    }

    /**
     * Resolves again, in the background, every party named in settings.yml and fees.yml, and reports
     * what does not resolve. For when the parties a name can find may have changed.
     */
    private void reresolveParties() {
        compileLevyCatalog(false);
        resolveDefaultParties();
    }

    /** The Business plugin has registered its firm lookup: at enable, or on a reload. */
    private void onFirmLookupRegistered() {
        if (!this.firstTickRan) {
            // At once, as at startup, so that no sale locks its fees without a firm's levy. The first
            // tick reports the levies and resolves the default parties.
            compileLevyCatalog(true);
            return;
        }
        // A catalog is in use by now, so the parties are resolved again in the background, as on a reload.
        reresolveParties();
    }

    /** Logs a warning for each levy a plot or an authority has chosen that the catalog no longer has. */
    private void warnMissingLevyChoices(@NotNull LevyCatalog catalog) {
        try {
            for (String name : ConfiguredLevyCatalog.missingChoices(catalog, this.logic.listChosenLevyNames())) {
                getLogger().warning("The levy '" + name + "' is chosen for some plots or authorities, but fees.yml"
                        + " no longer defines it. They use their authority's choice or the default levy instead"
                        + " until the choice is changed.");
            }
        } catch (RuntimeException ex) {
            getLogger().log(Level.WARNING, "Could not check the levy choices against fees.yml", ex);
        }
    }

    private DatabaseSettings loadDatabaseSettings() throws IOException {
        ConfigurationNode settingsRoot = copyDefaultsYaml("database");
        return settingsRoot.get(DatabaseSettings.class);
    }

    private RegionProfileSettings loadRegionFlagSettings() throws IOException {
        ConfigurationNode settingsRoot = copyDefaultsYaml("profiles");
        return settingsRoot.get(RegionProfileSettings.class);
    }

    private RegionTagSettings loadRegionTagSettings() throws IOException {
        ConfigurationNode settingsRoot = copyDefaultsYaml("region-tags");
        return settingsRoot.get(RegionTagSettings.class);
    }

    private TaxSettings loadTaxSettings() throws IOException {
        ConfigurationNode settingsRoot = copyDefaultsYaml("taxes");
        return settingsRoot.get(TaxSettings.class);
    }

    private FeeSettings loadFeeSettings() throws IOException {
        ConfigurationNode settingsRoot = copyDefaultsYaml("fees");
        return settingsRoot.get(FeeSettings.class);
    }

    private void unregisterTagPermissions(@NotNull RealtyTags realtyTags) {
        PluginManager pluginManager = getServer().getPluginManager();
        for (ConfigRegionTag tag : realtyTags.values()) {
            if (tag.permission() != null) {
                pluginManager.removePermission(tag.permission().node());
            }
        }
    }

    private void registerTagPermissions(@NotNull RealtyTags realtyTags) {
        PluginManager pluginManager = getServer().getPluginManager();
        for (ConfigRegionTag tag : realtyTags.values()) {
            if (tag.permission() == null) {
                continue;
            }
            PermissionDefault bukkitPermission = toBukkitPermission(tag);
            try {
                pluginManager.addPermission(new Permission(tag.permission().node(),
                        bukkitPermission));
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Failed to register tag permission because it already exists: " + tag.permission()
                        .node());
            }
        }
    }

    private void warnOrphanedTags() {
        executorState.dbExec().execute(() -> {
            try (SqlSessionWrapper session = database.openSession(true)) {
                List<String> dbTagIds = session.regionTagMapper().selectDistinctTagIds();
                Set<String> configTagIds = realtyTags.get().tagIds();
                List<String> orphaned = dbTagIds.stream()
                        .filter(tagId -> !configTagIds.contains(tagId))
                        .toList();
                if (!orphaned.isEmpty()) {
                    getLogger().warning(
                            "Found orphaned tags in the database that are not in region-tags.yml: "
                                    + String.join(", ", orphaned)
                                    + ". Run /realty cleanup tags to remove them.");
                }
            } catch (Exception ex) {
                getLogger().warning("Failed to check for orphaned tags: " + ex.getMessage());
            }
        });
    }

    private void reloadMessages() throws IOException {
        ConfigurationNode node = copyDefaultsYaml("messages");
        this.messageContainer.load(node);
    }

    private void configureRegionFlagService(@NotNull RegionProfileSettings settings) {
        this.regionProfileService.clearGroupedFlagProfiles();
        this.regionProfileService.clearGroupedSignProfiles();
        Map<RegionState, RegionProfile> global = settings.global();
        if (global != null) {
            for (Map.Entry<RegionState, RegionProfile> entry : global.entrySet()) {
                this.regionProfileService.setGlobalFlagProfile(
                        entry.getKey(), entry.getValue().priority(), entry.getValue().flags());
                if (entry.getValue().sign() != null) {
                    this.regionProfileService.setGlobalSignProfile(
                            entry.getKey(), entry.getValue().sign());
                }
            }
        }
        List<GroupedRegionProfile> grouped = settings.grouped();
        if (grouped != null) {
            for (GroupedRegionProfile group : grouped) {
                Map<RegionState, RegionProfileService.FlagProfile> stateProfiles = new HashMap<>();
                Map<RegionState, SignProfile> signProfiles = new HashMap<>();
                for (Map.Entry<RegionState, RegionProfile> entry : group.states().entrySet()) {
                    stateProfiles.put(entry.getKey(),
                            new RegionProfileService.FlagProfile(
                                    entry.getValue().priority(), entry.getValue().flags()));
                    if (entry.getValue().sign() != null) {
                        signProfiles.put(entry.getKey(), entry.getValue().sign());
                    }
                }
                this.regionProfileService.addGroupedFlagProfile(group.regions(), stateProfiles);
                if (!signProfiles.isEmpty()) {
                    this.regionProfileService.addGroupedSignProfile(group.regions(), signProfiles);
                }
            }
        }
    }

    private void performReload() throws IOException {
        this.settings.set(loadSettings());
        this.regionFlagSettings.set(loadRegionFlagSettings());
        unregisterTagPermissions(this.realtyTags.get());
        this.realtyTags.set(new RealtyTags(loadRegionTagSettings()));
        registerTagPermissions(this.realtyTags.get());
        configureRegionFlagService(this.regionFlagSettings.get());
        this.profileApplicator.applyAll(this.settings.get().profileReapplyPerTick());
        this.taxSettings.set(loadTaxSettings());
        this.feeSettings.set(loadFeeSettings());
        reresolveParties();
        restartPlotAccessTimer();
        reloadMessages();
        warnOrphanedTags();
        reloadModules();
    }

    private void startModules() {
        Path moduleDir = getDataFolder().toPath().resolve("modules");
        try {
            Files.createDirectories(moduleDir);
            startModuleManager(moduleDir);
            if (this.moduleManager.getActiveModules().isEmpty()) {
                getLogger().warning("No notification delivery module is installed. Realty fires notification "
                        + "events but delivers nothing on its own; every notification (sale, lease, offer, "
                        + "auction, etc.) will reach nobody. Install a delivery module by placing "
                        + "chat-adapter.jar or player-notifications-adapter.jar in " + moduleDir + ".");
            } else if (!this.moduleManager.getActiveModules().containsKey("chat-adapter")
                    && !this.moduleManager.getActiveModules().containsKey("player-notifications-adapter")) {
                // player-notifications-adapter is a deliberate alternative to chat delivery, so stay quiet when it
                // is installed rather than nagging a PN-only server at every startup.
                getLogger().warning("The chat-adapter module is not installed. Online players will not "
                        + "receive chat notifications. Install it by placing chat-adapter.jar in "
                        + moduleDir + ".");
            }
            if (getServer().getPluginManager().isPluginEnabled("Essentials")
                    && !this.moduleManager.getActiveModules().containsKey("essentials-adapter")) {
                getLogger().warning("Essentials is enabled, but the essentials-adapter module is not loaded. "
                        + "Offline players will not receive mail notifications and EssentialsX-based teleport "
                        + "safety will not be applied. Place essentials-adapter.jar in " + moduleDir + " to enable it.");
            }
        } catch (IOException ex) {
            // A broken module directory is not worth taking the whole plugin down for.
            getLogger().severe("Failed to load modules from " + moduleDir + ": " + ex.getMessage());
        }
    }

    /**
     * Starts the module manager, surviving a module jar that cannot even be class-loaded.
     *
     * <p>{@code ModuleLoader} resolves each entry class with {@code Class.forName}, so a module
     * compiled against a plugin the server does not have throws {@link LinkageError} (in practice
     * {@code NoClassDefFoundError}) while the class is being loaded — before {@code initialize}, and
     * therefore outside the {@code ModuleInitializationException | RuntimeException} the lifecycle
     * manager catches. That is an {@code Error}, so it escaped {@code start()} and aborted Realty's
     * whole {@code onEnable}; a single mismatched module jar took the plugin down with it.</p>
     *
     * <p>Caught here, Realty enables with whatever modules did load. Because {@code start()} loads
     * every module in one call, a linkage failure part-way through may leave none active — the
     * "no delivery module" warning below then fires on its own and says so in operator terms. Only
     * {@code LinkageError} is caught; every other {@code Error} still propagates.</p>
     */
    private void startModuleManager(@NotNull Path moduleDir) throws IOException {
        try {
            this.moduleManager.start();
        } catch (LinkageError error) {
            getLogger().log(Level.SEVERE,
                    "Failed to load one or more modules: a module in " + moduleDir + " references a plugin "
                            + "that is not installed; that module's jar must be removed or its dependency "
                            + "installed. Realty is continuing with whatever modules did load.", error);
        }
    }

    /**
     * Asks every reloadable module to refresh its configuration. Called from {@code /realty reload},
     * which runs off the main thread, so the manager access is marshalled back onto it.
     */
    private void reloadModules() {
        if (this.moduleManager == null) {
            return;
        }
        this.executorState.mainThreadExec().execute(() -> {
            this.moduleManager.getActiveModules().forEach((moduleName, loadedModule) -> {
                if (!loadedModule.manifest().reloadable()) {
                    // Skip modules that declare themselves non-reloadable; reloading them would
                    // fail by design and only produce a warning operators are trained to ignore.
                    return;
                }
                this.moduleManager.reloadAsync(moduleName).exceptionally(error -> {
                    getLogger().warning("Failed to reload module " + moduleName + ": "
                            + error.getMessage());
                    return null;
                });
            });
        });
    }

    private void registerCommands(
            @NotNull RealtyPaperApi paperApi,
            @NotNull ExecutorState executorState,
            @NotNull MessageContainer messageContainer,
            @NotNull SafeLocationFinder safeLocationFinder
    ) {
        String version = getPluginMeta().getVersion();
        var helpCommand = new HelpCommand(messageContainer);

        RegionRights regionRights = new RegionRights(this.actorContexts, this.logic, executorState);
        SubregionWand subregionWand = new SubregionWand(this, this.settings);
        SubregionWandManager subregionWandManager = new SubregionWandManager();
        RedefineReplies redefineReplies = new RedefineReplies(messageContainer, this.eventDispatch);
        SubregionDialog subregionDialog = new SubregionDialog(paperApi, executorState,
                this.database, subregionWandManager, this.settings, this.realtyTags,
                messageContainer, this.actorContexts, regionRights, redefineReplies, this.partyNames);
        PluginManager pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(
                new SubregionWandListener(this, subregionWand, subregionWandManager,
                        messageContainer), this);
        pluginManager.registerEvents(
                new RegionNotificationListener(messageContainer, this.partyNames, this.partyNotices, this.settings,
                        Clock.systemUTC()), this);

        PartySuggestions partyNameSuggestions = new PartySuggestions(getServer(), this.treasury, this.firmLookup, this.logic,
                executorState.dbExec(), Clock.systemUTC());
        SuggestionProvider<Source> partySuggestions = partyNameSuggestions.parties();
        SetRouter setRouter = new SetRouter(paperApi, this.actorContexts, messageContainer, executorState,
                getLogger());
        AccessNames accessNames = new AccessNames(this.firmStaff, this.partyNames::accountName);
        BuyingParty buyingParty = new BuyingParty(this.partyResolver, this.actorContexts,
                partyNameSuggestions.spendable(), paperApi, accessNames, this.partyNames, executorState, messageContainer);
        OffererFinder offererFinder = new OffererFinder(paperApi, this.partyResolver, this.actorContexts, buyingParty,
                accessNames, this.partyNames, executorState, messageContainer);
        List<CustomCommandBean> commands = List.of(
                new VersionCommand(version),
                new PlotAccessCommandGroup(regionRights,
                        new PlotAccessResolver(this.partyResolver, this.firmLookup, this.firmStaff, this.logic,
                                this.partyNames::display, this.partyNames::accountName),
                        new PlotAccessEditor(this.logic, this.plotAccessSync,
                                () -> new AccessSources(this.titleOwners, this.firmStaff), this.paperApi,
                                executorState.dbExec(), executorState.mainThreadExec()),
                        accessNames, partySuggestions, executorState, messageContainer),
                new AgentInviteCommand(getServer(), paperApi, this.actorContexts, regionRights, executorState, messageContainer,
                        this.eventDispatch, this.partyNames),
                new AgentInviteAcceptCommand(paperApi, this.actorContexts, executorState, messageContainer,
                        this.eventDispatch),
                new AgentInviteRejectCommand(paperApi, messageContainer, this.eventDispatch),
                new AgentInviteWithdrawCommand(getServer(), paperApi, regionRights, executorState, messageContainer,
                        this.eventDispatch, this.partyNames),
                new AgentRemoveCommand(getServer(), paperApi, regionRights, executorState, messageContainer,
                        this.eventDispatch, this.partyNames),
                new AuctionCommandGroup(paperApi,
                        this.actorContexts,
                        buyingParty,
                        executorState,
                        this.settings,
                        messageContainer,
                        this.partyNames),
                new BuyCommand(paperApi, buyingParty, executorState, messageContainer, this.eventDispatch,
                        this.partyNames),
                new CreateCommand(getServer(), paperApi, this.defaultParties, this.partyResolver, partySuggestions,
                        executorState, messageContainer, this.eventDispatch),
                new RegisterCommand(getServer(), paperApi, this.defaultParties, this.partyResolver, partySuggestions,
                        executorState, messageContainer, this.eventDispatch),
                new DeleteCommand(paperApi, messageContainer, this.eventDispatch),
                new RenameCommand(paperApi, this.actorContexts, executorState, messageContainer,
                        this.eventDispatch),
                new RedefineCommand(paperApi, this.actorContexts, executorState, messageContainer,
                        redefineReplies),
                new GroupCommandGroup(paperApi, this.partyResolver,
                        partyNameSuggestions.groups(),
                        partyNameSuggestions.accounts(),
                        executorState, messageContainer, this.partyNames),
                new HistoryCommand(getServer(), paperApi, this.settings, messageContainer, this.partyNames),
                new InfoCommand(paperApi,
                        this.settings,
                        this.database,
                        this.realtyTags,
                        messageContainer,
                        this.partyNames,
                        this.logic,
                        accessNames,
                        getLogger()),
                new ListCommand(paperApi, this.logic, this.partyResolver, partySuggestions, executorState,
                        messageContainer, this.partyNames),
                new OfferCommandGroup(getServer(),
                        paperApi,
                        this.actorContexts,
                        offererFinder,
                        new OffererSuggestions(offererFinder, buyingParty, executorState, Clock.systemUTC()),
                        buyingParty,
                        executorState,
                        messageContainer,
                        this.partyNames,
                        this.settings),
                new FeeCommandGroup(paperApi, this.actorContexts, this.partyResolver, partySuggestions,
                        executorState, messageContainer, this.partyNames, this.partyRecipients, this.eventDispatch,
                        getLogger()),
                new LevyCommandGroup(paperApi, this.actorContexts, executorState, messageContainer,
                        this.partyNames),
                new ExtendCommand(paperApi, messageContainer, this.eventDispatch),
                new RentCommand(paperApi, messageContainer, this.eventDispatch),
                new RentableCommand(paperApi, this.actorContexts, executorState, messageContainer),
                new UnrentCommand(paperApi, messageContainer, this.eventDispatch),
                new SchematicCommandGroup(this.logic,
                        regionRights,
                        this.executorState,
                        new TickScheduler.Bukkit(this),
                        this.captureCooldown,
                        this.captureRegistry,
                        this.settings,
                        messageContainer,
                        getLogger()),
                new SetCommandGroup(getServer(), paperApi, this.partyResolver, partySuggestions,
                        executorState, messageContainer,
                        this.eventDispatch, this.partyNames, setRouter),
                new ModifyCommandGroup(paperApi, this.actorContexts, executorState, messageContainer,
                        this.eventDispatch, this.partyNames),
                new TerminateCommand(paperApi, this.actorContexts, executorState, messageContainer,
                        this.eventDispatch),
                new TransferCommand(paperApi, regionRights, this.partyResolver, partySuggestions,
                        executorState, messageContainer, this.eventDispatch, this.partyNames),
                new UnsetCommandGroup(paperApi, messageContainer, setRouter),
                new ModuleCommandGroup(this.moduleManager, executorState, messageContainer),
                new SyncCommand(this.plotAccessSync, messageContainer),
                new ReloadCommand(executorState, () -> {
                    performReload();
                    return null;
                }, messageContainer),
                new SignCommand(getServer(), paperApi, this.actorContexts, executorState, messageContainer),
                new TeleportCommand(getServer(), getLogger(), paperApi, this.settings, messageContainer, safeLocationFinder),
                new SubregionCommandGroup(subregionWand, subregionWandManager, subregionDialog,
                        messageContainer, paperApi, this.actorContexts, executorState, this.eventDispatch,
                        () -> this.settings.get().terminationNoticeSeconds()),
                new CleanupCommandGroup(this.database,
                        executorState,
                        this.realtyTags,
                        messageContainer),
                new TagCommandGroup(this.database,
                        executorState,
                        this.realtyTags,
                        messageContainer),
                new SearchCommand(
                        new SearchDialog(this.database, executorState,
                                this.realtyTags, messageContainer),
                        messageContainer)
        );

        var manager = PaperCommandManager.builder(PaperSimpleSenderMapper.simpleSenderMapper())
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(this);
        manager.brigadierManager().setNativeNumberSuggestions(true);
        PartyNameParser.registerBrigadierMappings(manager.brigadierManager());
        Command.Builder<Source> rootBuilder = manager.commandBuilder("realty", "rl");
        // Register help commands and proxy the root literal to the base help command
        List<Command<? extends Source>> helpCommands = helpCommand.commands(rootBuilder);
        for (Command<? extends Source> cmd : helpCommands) {
            manager.command(cmd);
        }
        manager.command(rootBuilder.proxies(helpCommands.getFirst()));
        for (CustomCommandBean bean : commands) {
            for (Command<? extends Source> cmd : bean.commands(rootBuilder)) {
                manager.command(cmd);
            }
        }
    }

    private void copyResourceTemplate(@NotNull String resourceName,
                                      @NotNull String targetName) throws IOException {
        File file = new File(getDataFolder(), targetName);
        try (InputStream inputStream = getResource(resourceName)) {
            if (inputStream == null) {
                getLogger().severe("Failed to find resource: " + resourceName);
                return;
            }
            try (FileOutputStream fileOutputStream = new FileOutputStream(file)) {
                inputStream.transferTo(fileOutputStream);
            }
        }
    }

    private ConfigurationNode copyDefaultsYaml(@NotNull String resourceName) throws IOException {
        return copyDefaultsYaml(resourceName, ConfigDefaults::mergeEveryKey);
    }

    /** @param merge adds what the shipped defaults have and the file lacks, as {@link ConfigDefaults} does */
    private ConfigurationNode copyDefaultsYaml(@NotNull String resourceName,
                                               @NotNull BiConsumer<ConfigurationNode, ConfigurationNode> merge)
            throws IOException {
        String fileName = resourceName + ".yml";
        File file = new File(getDataFolder(), fileName);
        if (!file.exists()) {
            try (FileOutputStream fileOutputStream = new FileOutputStream(file);
                 InputStream inputStream = getResource(fileName)) {
                if (inputStream == null) {
                    getLogger().severe("Failed to copy default resource: " + fileName);
                } else {
                    inputStream.transferTo(fileOutputStream);
                }
            }
        }
        YamlConfigurationLoader existingLoader = yamlLoader()
                .file(file)
                .build();
        ConfigurationNode existingRoot = existingLoader.load();
        try (InputStream defaultStream = getResource(fileName)) {
            if (defaultStream != null) {
                YamlConfigurationLoader defaultsLoader = yamlLoader()
                        .source(() -> new BufferedReader(
                                new InputStreamReader(defaultStream, StandardCharsets.UTF_8)))
                        .build();
                ConfigurationNode defaultsRoot = defaultsLoader.load();
                merge.accept(existingRoot, defaultsRoot);
                existingLoader.save(existingRoot);
            }
        }
        return existingRoot;
    }


    private YamlConfigurationLoader.Builder yamlLoader() {
        return YamlConfigurationLoader.builder()
                .defaultOptions(options -> options.serializers(builder -> builder
                        .register(Component.class, ComponentSerializer.MINI_MESSAGE)
                        .register(SimpleDateFormat.class, SimpleDateFormatSerializer.INSTANCE)))
                .nodeStyle(NodeStyle.BLOCK);
    }
}
