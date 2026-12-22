package io.github.md5sha256.realty.command;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.CurrencyFormatter;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.ExtensionCap;
import io.github.md5sha256.realty.command.util.SubregionSelectionValidator;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.mapper.RegionTagMapper;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.ConfigRegionTag;
import io.github.md5sha256.realty.settings.RealtyTags;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import io.github.md5sha256.realty.wand.SubregionWandManager;
import io.github.md5sha256.realty.wand.WandSelection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Guided two-page dialog for creating a subregion from the player's wand selection.
 *
 * <p>Page 1 collects the parent freehold (auto-detected from the selection), name, price and
 * duration; page 2 is a plain-English confirmation. Submit calls
 * {@link RealtyPaperApi#quickCreateSubregion}. Modelled on {@code SearchDialog}.</p>
 */
public final class SubregionDialog {

    static final String BYPASS_PERMISSION = "realty.command.subregion.confirm.bypass";

    private static final String INPUT_PARENT = "parent";
    private static final String INPUT_NAME = "name";
    private static final String INPUT_PRICE = "price";
    private static final String INPUT_DURATION_AMOUNT = "duration_amount";
    private static final String INPUT_DURATION_UNIT = "duration_unit";
    private static final String INPUT_UNLIMITED_RENEWALS = "unlimited_renewals";
    private static final String INPUT_MAX_RENEWALS = "max_renewals";
    private static final String INPUT_HEIGHT = "height";
    private static final String TAG_INPUT_PREFIX = "tag_";
    private static final int DEFAULT_HEIGHT = 16;
    /** Lets a player redefine any subregion with the wand, rented or not. */
    private static final String REDEFINE_OTHERS_PERMISSION = "realty.command.subregion.redefine.others";
    private static final int FORM_INPUT_WIDTH = 200;
    /** Stored as the lease's max renewals to mean "no cap"; the backend maps any negative to NULL. */
    private static final int UNLIMITED_RENEWALS = -1;
    private static final ClickCallback.Options CLICK_OPTIONS =
            ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).build();

    private final RealtyPaperApi api;
    private final ExecutorState executorState;
    private final Database database;
    private final SubregionWandManager wandManager;
    private final AtomicReference<Settings> settings;
    private final AtomicReference<RealtyTags> realtyTags;
    private final MessageContainer messages;
    private final ActorContexts actors;
    private final RegionRights rights;
    private final RedefineReplies replies;
    private final PartyNames partyNames;
    private final ConcurrentHashMap<UUID, SubregionState> playerStates = new ConcurrentHashMap<>();

    public SubregionDialog(@NotNull RealtyPaperApi api,
                           @NotNull ExecutorState executorState,
                           @NotNull Database database,
                           @NotNull SubregionWandManager wandManager,
                           @NotNull AtomicReference<Settings> settings,
                           @NotNull AtomicReference<RealtyTags> realtyTags,
                           @NotNull MessageContainer messages,
                           @NotNull ActorContexts actors,
                           @NotNull RegionRights rights,
                           @NotNull RedefineReplies replies,
                           @NotNull PartyNames partyNames) {
        this.api = api;
        this.actors = actors;
        this.rights = rights;
        this.replies = replies;
        this.partyNames = partyNames;
        this.executorState = executorState;
        this.database = database;
        this.wandManager = wandManager;
        this.settings = settings;
        this.realtyTags = realtyTags;
        this.messages = messages;
    }

    /**
     * Opens the creation dialog for the player, auto-detecting candidate parent freeholds from the
     * current wand selection.
     */
    public void open(@NotNull Player player) {
        WandSelection wandSelection = wandManager.get(player.getUniqueId());
        if (wandSelection == null || !wandSelection.isComplete()) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_SELECTION_INCOMPLETE));
            return;
        }
        if (!wandSelection.heightSet()) {
            // No vertical span chosen yet — collect it first, then this dialog reopens.
            showHeightDialog(player, wandSelection, null);
            return;
        }
        Region selection = wandSelection.toRegion();
        World world = wandSelection.world();

        int minVolume = settings.get().subregionMinVolume();
        long volume = SubregionSelectionValidator.blockVolume(selection);
        if (volume < minVolume) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_TOO_SMALL,
                    Placeholder.unparsed("volume", String.valueOf(volume)),
                    Placeholder.unparsed("min-volume", String.valueOf(minVolume))));
            return;
        }

        RegionManager regionManager = regionManager(world);
        if (regionManager == null) {
            player.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                    Placeholder.unparsed("error", "Region manager unavailable")));
            return;
        }

        boolean canBypass = player.hasPermission(BYPASS_PERMISSION);
        List<ProtectedRegion> geometricCandidates =
                SubregionSelectionValidator.candidateParents(selection, regionManager);
        if (geometricCandidates.isEmpty()) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_PARENT_OUTSIDE));
            return;
        }

        UUID worldId = world.getUID();
        Collection<String> blacklist = settings.get().subregionTagBlacklist();

        // Filter to actual freeholds the player runs that aren't tag-blacklisted, without blocking a
        // worker thread.
        List<CompletableFuture<CandidateCheck>> checks = new ArrayList<>();
        for (ProtectedRegion candidate : geometricCandidates) {
            String id = candidate.getId();
            CompletableFuture<FreeholdContractEntity> freehold = api.getFreeholdContract(id, worldId);
            CompletableFuture<List<String>> tags = blacklist.isEmpty()
                    ? CompletableFuture.completedFuture(List.of())
                    : api.getTagIdsByRegion(id, worldId);
            WorldGuardRegion parent = new WorldGuardRegion(candidate, world);
            CompletableFuture<Boolean> runs = rights.may(player, parent,
                    RegionRights.Owns.of(parent, WorldGuardPlugin.inst().wrapPlayer(player)),
                    RegionRights.Tier.MANAGE);
            checks.add(freehold.thenCombine(tags, (contract, tagList) -> {
                boolean blacklisted = false;
                for (String tag : tagList) {
                    if (blacklist.contains(tag)) {
                        blacklisted = true;
                        break;
                    }
                }
                return new CandidateCheck(id, contract, blacklisted, false, null);
            }).thenCombineAsync(runs,
                    (check, playerRuns) -> check.decided(playerRuns, player.getUniqueId(), partyNames),
                    executorState.dbExec()));
        }

        CompletableFuture.allOf(checks.toArray(new CompletableFuture[0]))
                .thenAcceptAsync(ignored -> {
                    SubregionState state = new SubregionState();
                    state.selection = selection;
                    state.world = world;
                    state.worldId = worldId;
                    state.extensionCap = ExtensionCap.of(player);
                    if (state.extensionCap instanceof ExtensionCap.AtMost(int max)) {
                        state.maxRenewals = String.valueOf(Math.min(SubregionState.DEFAULT_MAX_RENEWALS, max));
                    } else {
                        state.unlimitedRenewals = true;
                    }
                    boolean anyRun = false;
                    boolean anyFreehold = false;
                    for (CompletableFuture<CandidateCheck> check : checks) {
                        CandidateCheck result = check.join();
                        if (!result.runs() && !canBypass) {
                            continue;
                        }
                        anyRun = true;
                        if (result.freehold() == null) {
                            continue;
                        }
                        anyFreehold = true;
                        if (!result.blacklisted()) {
                            state.parentCandidates.add(result.id());
                            state.landlords.put(result.id(), result.landlord());
                        }
                    }
                    if (!anyRun) {
                        player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_NO_PARENT_CANDIDATES));
                        return;
                    }
                    if (state.parentCandidates.isEmpty()) {
                        // anyFreehold means the only thing stopping us is the tag blacklist;
                        // otherwise the owned region simply isn't a freehold parent.
                        player.sendMessage(messages.messageFor(anyFreehold
                                ? MessageKeys.SUBREGION_TAG_BLACKLISTED
                                : MessageKeys.SUBREGION_PARENT_NOT_FREEHOLD));
                        return;
                    }
                    state.parentId = state.parentCandidates.get(0);
                    for (ConfigRegionTag tag : realtyTags.get().values()) {
                        if (tag.permission() == null
                                || player.hasPermission(tag.permission().node())) {
                            state.permittedTagIds.add(tag.tagId());
                        }
                    }
                    playerStates.put(player.getUniqueId(), state);
                    showCreateDialog(player, state);
                }, executorState.mainThreadExec())
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_CREATE_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    /**
     * Who is paid the rent of a subregion: whoever holds the title of the land it is cut from, so that
     * an employee who subdivides their firm's plot does not collect the rent in person. The player who
     * creates it when nobody holds the title, or when they do not run the plot and an admin permission
     * let them in.
     */
    static @NotNull Party landlordOf(@Nullable Party titleHolder, @NotNull UUID creator, boolean creatorRunsPlot) {
        return titleHolder != null && creatorRunsPlot ? titleHolder : Party.personal(creator);
    }

    /**
     * A subregion's landlord and the name to show for it.
     *
     * @param parentTitleHolder who held the parent's title when the landlord was decided
     */
    record Landlord(@NotNull Party party, @NotNull String name, @Nullable Party parentTitleHolder) {}

    /** One line when every possible parent gives the same landlord; otherwise a line for each parent. */
    static @NotNull String landlordText(@NotNull Map<String, Landlord> landlords) {
        Set<String> names = new LinkedHashSet<>();
        landlords.values().forEach(landlord -> names.add(landlord.name()));
        if (names.size() == 1) {
            return "Landlord: " + names.iterator().next();
        }
        List<String> lines = new ArrayList<>();
        landlords.forEach((parentId, landlord) -> lines.add("Landlord in " + parentId + ": " + landlord.name()));
        return String.join("\n", lines);
    }

    /**
     * Opens the height dialog for the player's current footprint selection.
     */
    public void openHeight(@NotNull Player player) {
        WandSelection selection = wandManager.get(player.getUniqueId());
        if (selection == null || !selection.isComplete()) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_SELECTION_INCOMPLETE));
            return;
        }
        showHeightDialog(player, selection, null);
    }

    /**
     * Starts a wand redefine of {@code target}: the height dialog, then the confirm dialog. Main
     * thread.
     */
    public void openRedefine(@NotNull Player player, @NotNull WorldGuardRegion target) {
        WandSelection selection = wandManager.get(player.getUniqueId());
        if (selection == null || !selection.isComplete()) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_SELECTION_INCOMPLETE));
            return;
        }
        if (!selection.world().equals(target.world())) {
            player.sendMessage(messages.messageFor(MessageKeys.REDEFINE_WRONG_WORLD,
                    Placeholder.unparsed("region", target.region().getId())));
            return;
        }
        showHeightDialog(player, selection, target);
    }

    /**
     * Where the height slider starts: the selection's height once set, else the height of the
     * region being redefined, else {@value #DEFAULT_HEIGHT}; always between 1 and {@code maxHeight}.
     */
    static int initialHeight(@NotNull WandSelection selection, @Nullable WorldGuardRegion target, int maxHeight) {
        int height;
        if (selection.heightSet()) {
            height = selection.ceilingY() - selection.floorY() + 1;
        } else if (target != null) {
            height = target.region().getMaximumPoint().y() - target.region().getMinimumPoint().y() + 1;
        } else {
            height = DEFAULT_HEIGHT;
        }
        return Math.max(1, Math.min(maxHeight, height));
    }

    /**
     * @param target the region being redefined; {@code null} when creating a subregion. Continue
     *               goes to the redefine's confirm dialog for a target and to the creation dialog
     *               otherwise.
     */
    private void showHeightDialog(@NotNull Player player,
                                  @NotNull WandSelection selection,
                                  @Nullable WorldGuardRegion target) {
        World world = selection.world();
        // Floor is the lowest corner the player marked; the slider only sets how tall it is.
        int baseFloor = selection.minPointY();
        int worldMax = world.getMaxHeight() - 1;
        int maxHeight = Math.max(1, worldMax - baseFloor + 1);

        int currentHeight = initialHeight(selection, target, maxHeight);

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.numberRange(INPUT_HEIGHT, Component.text("Height"),
                        1f, (float) maxHeight)
                .width(250)
                .step(1f)
                .initial((float) currentHeight)
                .labelFormat("%s: %s blocks")
                .build());

        ClickCallback.Options clickOptions = CLICK_OPTIONS;

        DialogActionCallback previewCallback = (response, audience) -> {
            saveHeight(selection, response, baseFloor, worldMax);
            // On success the dialog closes and the wand's particle outline previews the full shape.
        };
        DialogActionCallback continueCallback = (response, audience) -> {
            saveHeight(selection, response, baseFloor, worldMax);
            if (target != null) {
                showRedefineConfirm(player, selection, target);
            } else {
                open(player);
            }
        };
        DialogActionCallback clearCallback = (response, audience) -> {
            wandManager.clear(player.getUniqueId());
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_SELECTION_CLEARED));
        };

        List<ActionButton> actions = new ArrayList<>();
        actions.add(ActionButton.builder(Component.text("Preview"))
                .width(150)
                .action(DialogAction.customClick(previewCallback, clickOptions))
                .build());
        actions.add(ActionButton.builder(Component.text("Continue", NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick(continueCallback, clickOptions))
                .build());
        actions.add(ActionButton.builder(Component.text("Clear", NamedTextColor.RED))
                .width(150)
                .action(DialogAction.customClick(clearCallback, clickOptions))
                .build());

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text(target == null ? "Step 1 of 3: Height" : "Step 1 of 2: Height"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(Component.text(
                                "Starts at the corners you placed. Drag to set the height."))))
                        .inputs(inputs)
                        .build())
                .type(DialogType.multiAction(actions,
                        ActionButton.builder(Component.text("Cancel")).width(150).build(),
                        1)));
        player.showDialog(dialog);
    }

    /** The redefine's last step: the old and new size, then Confirm or Cancel. Main thread. */
    private void showRedefineConfirm(@NotNull Player player, @NotNull WandSelection selection,
                                     @NotNull WorldGuardRegion target) {
        if (!selection.isReady()) {
            return;
        }
        long oldVolume = SubregionSelectionValidator.blockVolume(target.region());
        long newVolume = SubregionSelectionValidator.blockVolume(selection.toRegion());
        DialogActionCallback confirmCallback = (response, audience) -> confirmRedefine(player, target);
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Step 2 of 2: Confirm"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(Component.text("Redefine "
                                + target.region().getId() + ": " + oldVolume + " blocks to "
                                + newVolume + " blocks."))))
                        .build())
                .type(DialogType.confirmation(
                        ActionButton.builder(Component.text("Confirm", NamedTextColor.GREEN))
                                .width(150)
                                .action(DialogAction.customClick(confirmCallback, CLICK_OPTIONS))
                                .build(),
                        ActionButton.builder(Component.text("Cancel")).width(150).build())));
        player.showDialog(dialog);
    }

    /** Redefines the player's target with their wand selection, and clears the selection if it took. */
    private void confirmRedefine(@NotNull Player player, @NotNull WorldGuardRegion target) {
        UUID playerId = player.getUniqueId();
        WandSelection selection = wandManager.get(playerId);
        if (selection == null || !selection.isReady()) {
            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_SELECTION_INCOMPLETE));
            return;
        }
        // The selection carries its world: one marked in another world since is refused by the API.
        Region shape = selection.toRegion();
        String regionId = target.region().getId();
        boolean bypass = player.hasPermission(REDEFINE_OTHERS_PERMISSION);
        CompletableFuture
                .supplyAsync(() -> actors.forRegion(player, bypass, target), executorState.dbExec())
                .thenComposeAsync(actor -> api.redefineRegion(target, shape, actor), executorState.mainThreadExec())
                .thenAcceptAsync(result -> {
                    if (result instanceof RealtyPaperApi.RedefineRegionResult.Redefined
                            || result instanceof RealtyPaperApi.RedefineRegionResult.WorldGuardSaveError) {
                        wandManager.clear(playerId);
                    }
                    replies.report(player, Optional.of(playerId), regionId, result);
                }, executorState.mainThreadExec())
                .exceptionally(ex -> {
                    replies.error(player, ex);
                    return null;
                });
    }

    private void saveHeight(@NotNull WandSelection selection,
                            @NotNull DialogResponseView response,
                            int baseFloor, int worldMax) {
        Float raw = response.getFloat(INPUT_HEIGHT);
        int height = raw == null ? DEFAULT_HEIGHT : Math.max(1, Math.round(raw));
        int ceiling = Math.min(worldMax, baseFloor + height - 1);
        selection.setHeight(baseFloor, ceiling);
    }

    private void showCreateDialog(@NotNull Player player, @NotNull SubregionState state) {
        List<DialogInput> inputs = new ArrayList<>();

        List<SingleOptionDialogInput.OptionEntry> parentEntries = new ArrayList<>();
        for (String id : state.parentCandidates) {
            parentEntries.add(SingleOptionDialogInput.OptionEntry.create(
                    id, Component.text(id), id.equals(state.parentId)));
        }
        inputs.add(DialogInput.singleOption(INPUT_PARENT, Component.text("Region"),
                        parentEntries)
                .width(FORM_INPUT_WIDTH).labelVisible(true).build());

        inputs.add(DialogInput.text(INPUT_NAME, Component.text("Name"))
                .width(FORM_INPUT_WIDTH).initial(state.name).maxLength(40).build());

        inputs.add(DialogInput.text(INPUT_PRICE, Component.text("Price"))
                .width(FORM_INPUT_WIDTH).initial(state.price).maxLength(15).build());

        inputs.add(DialogInput.text(INPUT_DURATION_AMOUNT, Component.text("Lease length"))
                .width(FORM_INPUT_WIDTH).initial(state.durationAmount).maxLength(9).build());

        List<SingleOptionDialogInput.OptionEntry> unitEntries = new ArrayList<>();
        for (DurationUnit unit : DurationUnit.values()) {
            unitEntries.add(SingleOptionDialogInput.OptionEntry.create(
                    unit.name(), Component.text(unit.label),
                    unit.name().equals(state.durationUnit)));
        }
        inputs.add(DialogInput.singleOption(INPUT_DURATION_UNIT, Component.text("Unit"),
                        unitEntries)
                .width(FORM_INPUT_WIDTH).labelVisible(true).build());

        String renewalsLabel;
        if (state.extensionCap instanceof ExtensionCap.AtMost(int max)) {
            renewalsLabel = "Max renewals (up to " + max + ")";
        } else {
            inputs.add(DialogInput.bool(INPUT_UNLIMITED_RENEWALS, Component.text("Unlimited renewals"))
                    .initial(state.unlimitedRenewals).onTrue("true").onFalse("false").build());
            renewalsLabel = "Max renewals (if limited)";
        }
        inputs.add(DialogInput.text(INPUT_MAX_RENEWALS, Component.text(renewalsLabel))
                .width(FORM_INPUT_WIDTH).initial(state.maxRenewals).maxLength(6).build());

        ClickCallback.Options clickOptions = CLICK_OPTIONS;

        DialogActionCallback nextCallback = (response, audience) -> {
            saveCreate(state, response);
            RegionManager regionManager = regionManager(state.world);
            state.error = regionManager == null
                    ? error("Region manager unavailable")
                    : validate(player, state, regionManager);
            if (state.error != null) {
                showCreateDialog(player, state);
                return;
            }
            showConfirmDialog(player, state);
        };
        DialogActionCallback tagsCallback = (response, audience) -> {
            saveCreate(state, response);
            showTagDialog(player, state);
        };

        List<ActionButton> actions = new ArrayList<>();
        actions.add(ActionButton.builder(Component.text("Next", NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick(nextCallback, clickOptions))
                .build());
        if (!state.permittedTagIds.isEmpty()) {
            actions.add(ActionButton.builder(Component.text("Tags"))
                    .width(150)
                    .action(DialogAction.customClick(tagsCallback, clickOptions))
                    .build());
        }

        List<DialogBody> body = new ArrayList<>();
        if (state.error != null) {
            body.add(DialogBody.plainMessage(state.error.colorIfAbsent(NamedTextColor.RED)));
        }
        body.add(DialogBody.plainMessage(Component.text(landlordText(state.landlords))));
        // The error is a one-shot for this reopen; don't keep it around for Back/Done navigation.
        state.error = null;

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Step 2 of 3: Details"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .inputs(inputs)
                        .build())
                .type(DialogType.multiAction(actions,
                        ActionButton.builder(Component.text("Cancel")).width(150).build(),
                        1)));
        player.showDialog(dialog);
    }

    private void showTagDialog(@NotNull Player player, @NotNull SubregionState state) {
        RealtyTags tags = realtyTags.get();
        List<DialogInput> inputs = new ArrayList<>();
        for (int i = 0; i < state.permittedTagIds.size(); i++) {
            String tagId = state.permittedTagIds.get(i);
            ConfigRegionTag tag = tags.get(tagId);
            if (tag == null) {
                continue;
            }
            inputs.add(DialogInput.bool(TAG_INPUT_PREFIX + i, tag.tagDisplayName())
                    .initial(state.selectedTags.contains(tagId))
                    .onTrue("true").onFalse("false").build());
        }

        ClickCallback.Options clickOptions = CLICK_OPTIONS;

        DialogActionCallback doneCallback = (response, audience) -> {
            saveTags(state, response);
            showCreateDialog(player, state);
        };

        List<ActionButton> actions = new ArrayList<>();
        actions.add(ActionButton.builder(Component.text("Done", NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick(doneCallback, clickOptions))
                .build());

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Step 2 of 3: Tags"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(Component.text(
                                "Pick the tags for this subregion."))))
                        .inputs(inputs)
                        .build())
                .type(DialogType.multiAction(actions,
                        ActionButton.builder(Component.text("Cancel")).width(150).build(),
                        1)));
        player.showDialog(dialog);
    }

    private void showConfirmDialog(@NotNull Player player, @NotNull SubregionState state) {
        double price = parsePrice(state.price);

        String renewals = state.unlimitedRenewals ? "Unlimited" : state.maxRenewals;

        List<DialogBody> body = new ArrayList<>();
        body.add(DialogBody.plainMessage(Component.text()
                .append(Component.text("Renting out "))
                .append(Component.text(state.name, NamedTextColor.AQUA))
                .build()));
        body.add(DialogBody.plainMessage(Component.text(
                "Landlord: " + state.landlords.get(state.parentId).name())));
        body.add(DialogBody.plainMessage(Component.text()
                .append(Component.text("Price: "))
                .append(Component.text(CurrencyFormatter.format(price), NamedTextColor.GREEN))
                .build()));
        body.add(DialogBody.plainMessage(Component.text()
                .append(Component.text("Lease: "))
                .append(Component.text(durationSummary(state), NamedTextColor.GREEN))
                .build()));
        body.add(DialogBody.plainMessage(Component.text("Renewals: " + renewals)));
        if (!state.selectedTags.isEmpty()) {
            body.add(DialogBody.plainMessage(Component.text(
                    "Tags: " + String.join(", ", state.selectedTags))));
        }

        ClickCallback.Options clickOptions = CLICK_OPTIONS;

        DialogActionCallback confirmCallback = (response, audience) -> submit(player, state);
        DialogActionCallback backCallback = (response, audience) -> showCreateDialog(player, state);

        List<ActionButton> actions = new ArrayList<>();
        actions.add(ActionButton.builder(Component.text("Confirm", NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick(confirmCallback, clickOptions))
                .build());
        actions.add(ActionButton.builder(Component.text("Back"))
                .width(150)
                .action(DialogAction.customClick(backCallback, clickOptions))
                .build());

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("Step 3 of 3: Confirm"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .inputs(List.of())
                        .build())
                .type(DialogType.multiAction(actions,
                        ActionButton.builder(Component.text("Cancel")).width(150).build(),
                        actions.size())));
        player.showDialog(dialog);
    }

    private void submit(@NotNull Player player, @NotNull SubregionState state) {
        RegionManager regionManager = regionManager(state.world);
        state.error = regionManager == null
                ? error("Region manager unavailable")
                : validate(player, state, regionManager);
        if (state.error != null) {
            // Reopen the details dialog so the error is visible rather than hidden behind it.
            showCreateDialog(player, state);
            return;
        }
        ProtectedRegion parent = regionManager.getRegion(state.parentId);
        if (parent == null) {
            state.error = messages.messageFor(MessageKeys.SUBREGION_NO_FREEHOLD,
                    Placeholder.unparsed("region", state.parentId));
            showCreateDialog(player, state);
            return;
        }
        WorldGuardRegion parentRegion = new WorldGuardRegion(parent, state.world);
        double price = parsePrice(state.price);
        long durationSeconds = resolveDuration(state).toSeconds();
        int maxRenewals = resolveMaxRenewals(state);
        String name = state.name;

        Landlord landlord = state.landlords.get(state.parentId);
        boolean canBypass = player.hasPermission(BYPASS_PERMISSION);
        RegionRights.Owns owns = RegionRights.Owns.of(parentRegion, WorldGuardPlugin.inst().wrapPlayer(player));
        // Both are asked again as the subregion is created: the dialog may have been open for a while.
        Predicate<Party> stillTheirs = current -> Objects.equals(current, landlord.parentTitleHolder())
                && rights.decide(player, canBypass, parentRegion, owns, RegionRights.Tier.MANAGE).may();
        api.quickCreateSubregion(parentRegion, name, state.selection, price, durationSeconds, maxRenewals,
                        landlord.party(), stillTheirs)
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyPaperApi.QuickCreateSubregionResult.Success s -> {
                            wandManager.clear(player.getUniqueId());
                            playerStates.remove(player.getUniqueId());
                            applyTags(s.regionId(), state.world.getUID(), new LinkedHashSet<>(state.selectedTags));
                            player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_CREATE_SUCCESS,
                                    Placeholder.unparsed("region", s.regionId()),
                                    Placeholder.unparsed("parent", s.parentId())));
                        }
                        case RealtyPaperApi.QuickCreateSubregionResult.NoFreeholdContract nfc ->
                                player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_NO_FREEHOLD,
                                        Placeholder.unparsed("region", nfc.parentId())));
                        case RealtyPaperApi.QuickCreateSubregionResult.RegionExists re ->
                                player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_REGION_EXISTS,
                                        Placeholder.unparsed("region", re.regionId())));
                        case RealtyPaperApi.QuickCreateSubregionResult.ParentTitleChanged changed ->
                                player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_PARENT_TITLE_CHANGED,
                                        Placeholder.unparsed("region", changed.parentId())));
                        case RealtyPaperApi.QuickCreateSubregionResult.Error error ->
                                player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_CREATE_ERROR,
                                        Placeholder.unparsed("error", error.message())));
                    }
                })
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    player.sendMessage(messages.messageFor(MessageKeys.SUBREGION_CREATE_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    private void applyTags(@NotNull String regionId, @NotNull UUID worldId, @NotNull Set<String> tagIds) {
        if (tagIds.isEmpty()) {
            return;
        }
        executorState.dbExec().execute(() -> {
            try (SqlSessionWrapper session = database.openSession(true)) {
                RegionTagMapper mapper = session.regionTagMapper();
                for (String tagId : tagIds) {
                    mapper.insertIfAbsent(tagId, regionId, worldId);
                }
            }
        });
    }

    /**
     * Validates the current form. Returns {@code null} when everything is valid, otherwise the
     * error message to show at the top of the details dialog. Geometry/ownership were already
     * enforced at {@link #open}; this re-checks the user-entered fields plus name uniqueness and
     * sibling overlap against the chosen parent.
     */
    private @Nullable Component validate(@NotNull Player player,
                                         @NotNull SubregionState state,
                                         @NotNull RegionManager regionManager) {
        if (state.name == null || !WorldGuardRegion.isValidName(state.name)) {
            return messages.messageFor(MessageKeys.SUBREGION_INVALID_NAME,
                    Placeholder.unparsed("region", String.valueOf(state.name)));
        }
        if (regionManager.getRegion(state.name) != null) {
            return messages.messageFor(MessageKeys.SUBREGION_REGION_EXISTS,
                    Placeholder.unparsed("region", state.name));
        }
        ProtectedRegion parent = regionManager.getRegion(state.parentId);
        if (parent == null) {
            return messages.messageFor(MessageKeys.SUBREGION_NO_FREEHOLD,
                    Placeholder.unparsed("region", String.valueOf(state.parentId)));
        }
        ProtectedRegion sibling = SubregionSelectionValidator.overlappingSibling(
                state.selection, parent, regionManager, null);
        if (sibling != null) {
            return messages.messageFor(MessageKeys.SUBREGION_OVERLAPS_SIBLING,
                    Placeholder.unparsed("sibling", sibling.getId()));
        }
        if (parsePrice(state.price) <= 0) {
            return error("Price must be more than 0.");
        }
        Duration duration = resolveDuration(state);
        if (duration == null || duration.isZero() || duration.isNegative()) {
            return error("Lease length must be more than 0.");
        }
        Integer maxRenewals = resolveMaxRenewals(state);
        if (maxRenewals == null) {
            return error("Max renewals must be 0 or more.");
        }
        // Read again, so a permission changed while the dialog was open applies, and keep the new
        // cap so the reopened dialog shows it. A capped player has no toggle to turn unlimited off.
        ExtensionCap cap = ExtensionCap.of(player);
        state.extensionCap = cap;
        if (cap instanceof ExtensionCap.AtMost) {
            state.unlimitedRenewals = false;
        }
        return cap.refusal(messages, maxRenewals).orElse(null);
    }

    private @NotNull Component error(@NotNull String text) {
        return messages.messageFor(MessageKeys.COMMON_ERROR, Placeholder.unparsed("error", text));
    }

    private void saveCreate(@NotNull SubregionState state, @NotNull DialogResponseView response) {
        String parent = response.getText(INPUT_PARENT);
        if (parent != null) {
            state.parentId = parent;
        }
        String name = response.getText(INPUT_NAME);
        if (name != null) {
            state.name = name.trim();
        }
        String price = response.getText(INPUT_PRICE);
        if (price != null) {
            state.price = price;
        }
        String amount = response.getText(INPUT_DURATION_AMOUNT);
        if (amount != null) {
            state.durationAmount = amount.trim();
        }
        String unit = response.getText(INPUT_DURATION_UNIT);
        if (unit != null) {
            state.durationUnit = unit;
        }
        Boolean unlimited = response.getBoolean(INPUT_UNLIMITED_RENEWALS);
        if (unlimited != null) {
            state.unlimitedRenewals = unlimited;
        }
        String renewals = response.getText(INPUT_MAX_RENEWALS);
        if (renewals != null) {
            state.maxRenewals = renewals.trim();
        }
    }

    private void saveTags(@NotNull SubregionState state, @NotNull DialogResponseView response) {
        for (int i = 0; i < state.permittedTagIds.size(); i++) {
            Boolean on = response.getBoolean(TAG_INPUT_PREFIX + i);
            if (on == null) {
                continue;
            }
            String tagId = state.permittedTagIds.get(i);
            if (on) {
                state.selectedTags.add(tagId);
            } else {
                state.selectedTags.remove(tagId);
            }
        }
    }

    /**
     * Returns the max-renewals value to store: {@code -1} for unlimited, otherwise the entered
     * count. Returns {@code null} if the entered count isn't a valid non-negative number.
     */
    private Integer resolveMaxRenewals(@NotNull SubregionState state) {
        if (state.unlimitedRenewals) {
            return UNLIMITED_RENEWALS;
        }
        try {
            int value = Integer.parseInt(state.maxRenewals.trim());
            return value < 0 ? null : value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Duration resolveDuration(@NotNull SubregionState state) {
        long amount;
        try {
            amount = Long.parseLong(state.durationAmount.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        if (amount <= 0) {
            return null;
        }
        return Duration.ofSeconds(amount * durationUnitOf(state).seconds);
    }

    private static DurationUnit durationUnitOf(@NotNull SubregionState state) {
        try {
            return DurationUnit.valueOf(state.durationUnit);
        } catch (IllegalArgumentException ex) {
            return DurationUnit.DAYS;
        }
    }

    private static String durationSummary(@NotNull SubregionState state) {
        return state.durationAmount + " "
                + durationUnitOf(state).label.toLowerCase(java.util.Locale.ROOT);
    }

    private static double parsePrice(String text) {
        if (text == null || text.isBlank()) {
            return -1;
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static RegionManager regionManager(@NotNull World world) {
        return WorldGuard.getInstance().getPlatform().getRegionContainer()
                .get(BukkitAdapter.adapt(world));
    }

    /**
     * The result of database-filtering one geometric candidate parent: whether it is a registered
     * freehold contract and whether it carries a blacklisted tag. Keeping both flags lets the
     * dialog explain exactly why no parent was usable.
     */
    private record CandidateCheck(@NotNull String id, @Nullable FreeholdContractEntity freehold,
                                  boolean blacklisted, boolean runs, @Nullable Landlord landlord) {
        /** Adds whether the player runs the plot, and so who the landlord is. May read Treasury for a name. */
        private @NotNull CandidateCheck decided(boolean playerRuns, @NotNull UUID player, @NotNull PartyNames names) {
            if (freehold == null) {
                return new CandidateCheck(id, null, blacklisted, playerRuns, null);
            }
            Party titleHolder = freehold.titleHolderParty();
            Party party = landlordOf(titleHolder, player, playerRuns);
            return new CandidateCheck(id, freehold, blacklisted, playerRuns,
                    new Landlord(party, names.display(party), titleHolder));
        }
    }
}
