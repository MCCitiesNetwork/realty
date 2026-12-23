package io.github.md5sha256.realty.command;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import io.github.md5sha256.realty.api.DurationFormatter;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.schematic.CaptureBounds;
import io.github.md5sha256.realty.schematic.CaptureCooldown;
import io.github.md5sha256.realty.schematic.CaptureEncoding;
import io.github.md5sha256.realty.schematic.CaptureRegistry;
import io.github.md5sha256.realty.schematic.Occlusion;
import io.github.md5sha256.realty.schematic.RegionVolume;
import io.github.md5sha256.realty.schematic.TickScheduler;
import io.github.md5sha256.realty.schematic.TickSlicedCopy;
import io.github.md5sha256.realty.settings.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Groups the schematic subcommands under {@code /realty schematic}.
 *
 * <ul>
 *   <li>{@code /realty schematic capture [region] [--force]} -- snapshot a region's blocks,
 *       from the block the player stands on up to the region's ceiling. Players only, and
 *       members of the region only unless they hold
 *       {@code realty.command.schematic.capture.others}.</li>
 * </ul>
 *
 * <p>The capture is spread across ticks rather than run to completion in one, so a
 * large region never stalls the server. It is not asynchronous: Paper forbids chunk
 * access off the main thread, so only the encode and the database write -- neither of
 * which touches the world -- leave it.</p>
 *
 * <p>What is stored is not a copy of the region. It is a hollowed one -- only the blocks
 * that can be seen from outside -- with no world position, written in Realty's own
 * format for the web preview to draw. WorldEdit cannot load it and nothing in Realty
 * reads it back, so this command can never be used to back a region up.</p>
 */
public record SchematicCommandGroup(
        @NotNull RealtyBackend backend,
        @NotNull RegionRights rights,
        @NotNull ExecutorState executors,
        @NotNull TickScheduler scheduler,
        @NotNull CaptureCooldown cooldown,
        @NotNull CaptureRegistry registry,
        @NotNull AtomicReference<Settings> settings,
        @NotNull MessageContainer messages,
        @NotNull Logger logger
) implements CustomCommandBean {

    private static final CommandFlag<Void> FORCE_FLAG =
            CommandFlag.<Source>builder("force")
                    .withDescription(Description.of("Bypass the per-region capture cooldown"))
                    .build();

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        return List.of(
                builder.literal("schematic")
                        .literal("capture")
                        .permission("realty.command.schematic.capture")
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .flag(FORCE_FLAG)
                        .handler(this::executeCapture)
                        .build()
        );
    }

    private void executeCapture(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        // Players only: the capture's floor is the block the sender stands on, and the
        // console stands nowhere. A console capture would have to guess a floor, and a
        // guessed floor is exactly the column of stone this command exists to leave out.
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }

        boolean force = ctx.flags().isPresent(FORCE_FLAG.name());
        // Where they stood when they asked: the check below may take a moment, and they may walk on.
        int floor = player.getLocation().getBlockY() - 1;

        // Membership is the gate: a capture publishes a region's blocks to an endpoint
        // anyone can read, so it is the region's own people who decide when that snapshot
        // is taken. Whoever runs the plot counts too -- they are not less entitled to it
        // than the people they added to it.
        if (player.hasPermission("realty.command.schematic.capture.others")
                || region.region().getMembers().contains(player.getUniqueId())) {
            capture(player, region, force, floor);
            return;
        }
        RegionRights.Owns owns = RegionRights.Owns.of(region, WorldGuardPlugin.inst().wrapPlayer(player));
        this.rights.may(player, region, owns, RegionRights.Tier.MANAGE).thenAcceptAsync(may -> {
            if (!may) {
                sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_NO_PERMISSION,
                        Placeholder.unparsed("region", region.region().getId())));
                return;
            }
            capture(player, region, force, floor);
        }, this.executors.mainThreadExec()).exceptionally(ex -> {
            this.logger.log(Level.WARNING, "Could not tell who runs " + region.region().getId(), ex);
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    /**
     * Captures the region from {@code floor}, the block the player stood on, up. From there a region
     * claimed from bedrock to the sky captures as the building and the ground it stands on, not the
     * column of stone beneath.
     */
    private void capture(@NotNull Player player, @NotNull WorldGuardRegion region, boolean force, int floor) {
        // Checked before the cooldown, so an unauthorised --force is refused outright
        // rather than silently ignored.
        if (force && !player.hasPermission("realty.command.schematic.capture.force")) {
            player.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_FORCE_NO_PERMISSION));
            return;
        }

        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        Settings current = this.settings.get();

        World weWorld = BukkitAdapter.adapt(region.world());
        // Read here, on the main thread, and carried along as a plain number. The encode
        // runs on the database executor and should ask WorldEdit's platform nothing.
        int dataVersion = WorldEdit.getInstance().getPlatformManager()
                .queryCapability(Capability.WORLD_EDITING).getDataVersion();
        Region weRegion = CaptureBounds.fromFloor(weWorld,
                region.region().getMinimumPoint(), region.region().getMaximumPoint(), floor);

        // The cap is hard: --force does not lift it. It guards the database write, and
        // a limit waivable by whoever hits it guards nothing. It is measured on what will
        // actually be copied, so a plot whose column would be too large still captures
        // from the ground up.
        long volume = RegionVolume.of(weRegion);
        if (RegionVolume.exceedsCap(weRegion, current.schematicMaxVolume())) {
            player.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_TOO_LARGE,
                    Placeholder.unparsed("region", regionId),
                    Placeholder.unparsed("volume", Long.toString(volume)),
                    Placeholder.unparsed("cap", Long.toString(current.schematicMaxVolume()))));
            return;
        }

        if (!force) {
            Duration remaining = this.cooldown.remaining(regionId, worldId,
                    Duration.ofSeconds(current.schematicCaptureCooldownSeconds()));
            if (remaining != null) {
                player.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_COOLDOWN,
                        Placeholder.unparsed("region", regionId),
                        Placeholder.unparsed("remaining", DurationFormatter.format(remaining))));
                return;
            }
        }

        // Registration is checked before a single block is read. The store at the end
        // of the capture reports the same condition, but by then the whole region has
        // been copied and encoded for a row that was never going to be written.
        // The lookup is a database call, so it leaves the main thread and comes back
        // before touching the world.
        this.executors.dbExec().execute(() -> {
            boolean registered;
            try {
                registered = this.backend.isRegistered(regionId, worldId);
            } catch (RuntimeException e) {
                this.logger.log(Level.WARNING,
                        "Failed to check registration for " + regionId, e);
                this.executors.mainThreadExec().execute(() ->
                        player.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_FAILED,
                                Placeholder.unparsed("region", regionId),
                                Placeholder.unparsed("error", String.valueOf(e.getMessage())))));
                return;
            }
            this.executors.mainThreadExec().execute(() -> {
                if (!registered) {
                    player.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_NOT_REGISTERED,
                            Placeholder.unparsed("region", regionId)));
                    return;
                }
                beginCapture(player, regionId, worldId, weWorld, weRegion, volume, current,
                        dataVersion);
            });
        });
    }

    /**
     * Starts the tick-sliced copy. Main thread only -- {@link CaptureRegistry} is not
     * thread-safe and the copy reads chunks.
     */
    private void beginCapture(@NotNull CommandSender sender,
                              @NotNull String regionId,
                              @NotNull UUID worldId,
                              @NotNull World weWorld,
                              @NotNull Region weRegion,
                              long volume,
                              @NotNull Settings current,
                              int dataVersion) {
        TickSlicedCopy copy = TickSlicedCopy.start(weWorld, weRegion,
                current.schematicCaptureBlocksPerTick(), this.scheduler,
                clipboard -> persist(sender, regionId, worldId, clipboard, dataVersion),
                reason -> {
                    this.registry.finish(regionId, worldId);
                    sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_ABORTED,
                            Placeholder.unparsed("region", regionId),
                            Placeholder.unparsed("reason", reason)));
                });

        // The cooldown usually prevents overlap, but --force bypasses it, so a second
        // capture has to be refused separately.
        if (!this.registry.begin(regionId, worldId, copy)) {
            copy.cancel();
            sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_ALREADY_RUNNING,
                    Placeholder.unparsed("region", regionId)));
            return;
        }

        sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_STARTED,
                Placeholder.unparsed("region", regionId),
                Placeholder.unparsed("volume", Long.toString(volume))));
    }

    /**
     * Encodes and stores off the main thread -- neither step touches the world -- then
     * returns to the main thread to report.
     */
    private void persist(@NotNull CommandSender sender,
                         @NotNull String regionId,
                         @NotNull UUID worldId,
                         @NotNull Clipboard clipboard,
                         int dataVersion) {
        this.executors.dbExec().execute(() -> {
            try {
                // Nothing here can be loaded by WorldEdit, and nothing that could be is kept.
                // One call, so that no step of it can be left out: the world position is
                // dropped, then what cannot be seen from outside, and what is left is
                // written in Realty's own layout.
                byte[] bytes = CaptureEncoding.encode(clipboard, Occlusion::hides, dataVersion);
                boolean stored = this.backend.storeSchematic(regionId, worldId, bytes);
                this.executors.mainThreadExec().execute(() -> {
                    if (stored) {
                        this.cooldown.record(regionId, worldId);
                        sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_CAPTURED,
                                Placeholder.unparsed("region", regionId),
                                Placeholder.unparsed("size", Integer.toString(bytes.length))));
                    } else {
                        sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_NOT_REGISTERED,
                                Placeholder.unparsed("region", regionId)));
                    }
                });
            } catch (IOException | RuntimeException e) {
                this.logger.log(Level.WARNING, "Failed to capture schematic for " + regionId, e);
                this.executors.mainThreadExec().execute(() ->
                        sender.sendMessage(messages.messageFor(MessageKeys.SCHEMATIC_FAILED,
                                Placeholder.unparsed("region", regionId),
                                Placeholder.unparsed("error", String.valueOf(e.getMessage())))));
            } finally {
                // In a finally so a thrown capture cannot wedge the region as
                // permanently in-flight.
                this.registry.finish(regionId, worldId);
            }
        });
    }
}
