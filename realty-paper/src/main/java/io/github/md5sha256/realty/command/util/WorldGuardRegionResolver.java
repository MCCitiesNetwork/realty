package io.github.md5sha256.realty.command.util;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Argument parser that resolves a {@link WorldGuardRegion} from either an explicit
 * region name argument or, when no argument is provided, the player's current location.
 *
 * <p>Use this as an <strong>optional</strong> argument so that the location fallback
 * triggers when the player omits the region name.</p>
 */
public class WorldGuardRegionResolver implements ArgumentParser<Source, WorldGuardRegion> {

    public static @NotNull ParserDescriptor<Source, WorldGuardRegion> worldGuardRegionResolver() {
        return ParserDescriptor.of(new WorldGuardRegionResolver(), WorldGuardRegion.class);
    }

    @Override
    public @NotNull ArgumentParseResult<WorldGuardRegion> parse(
            @NotNull CommandContext<Source> ctx,
            @NotNull CommandInput input
    ) {
        String regionName = input.readString();
        Source source = ctx.sender();
        World world = source.stack().getLocation().getWorld();
        RegionManager regionManager = WorldGuard.getInstance()
                .getPlatform()
                .getRegionContainer()
                .get(BukkitAdapter.adapt(world));

        if (regionManager == null) {
            return ArgumentParseResult.failure(
                    new IllegalArgumentException("No region manager found for world: " + world.getName()));
        }

        ProtectedRegion region = regionManager.getRegion(regionName);
        if (region == null) {
            return ArgumentParseResult.failure(
                    new IllegalArgumentException("Region not found: " + regionName));
        }

        return ArgumentParseResult.success(new WorldGuardRegion(region, world));
    }

    /**
     * Resolves a region by its world and id. Returns {@code null} when the world id is null or
     * either the world or the WorldGuard region cannot be found, for instance because the region
     * has been deleted. Must be called on the main thread.
     */
    public static @Nullable WorldGuardRegion resolve(@NotNull Server server, @Nullable UUID worldId,
                                                     @NotNull String regionId) {
        if (worldId == null) {
            return null;
        }
        World world = server.getWorld(worldId);
        if (world == null) {
            return null;
        }
        RegionManager regionManager = WorldGuard.getInstance().getPlatform()
                .getRegionContainer().get(BukkitAdapter.adapt(world));
        if (regionManager == null) {
            return null;
        }
        ProtectedRegion protectedRegion = regionManager.getRegion(regionId);
        return protectedRegion == null ? null : new WorldGuardRegion(protectedRegion, world);
    }

    /**
     * Resolves the highest-priority WorldGuard region at the given location.
     *
     * @param location the location to check
     * @return the resolved region, or {@code null} if no region contains the location
     */
    public static WorldGuardRegion resolveAtLocation(@NotNull Location location) {
        World world = location.getWorld();
        RegionManager regionManager = WorldGuard.getInstance()
                .getPlatform()
                .getRegionContainer()
                .get(BukkitAdapter.adapt(world));
        if (regionManager == null) {
            return null;
        }
        BlockVector3 position = BlockVector3.at(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        ApplicableRegionSet applicable = regionManager.getApplicableRegions(position);
        return applicable.getRegions()
                .stream()
                .max(Comparator.comparingInt(ProtectedRegion::getPriority))
                .map(best -> new WorldGuardRegion(best, world))
                .orElse(null);
    }

    /** Operations that narrow a registered region to a particular contract state. */
    public enum Operation { REGISTERED, REGISTER, BUY, RENT, TENANCY, OWNED, TRANSFER, TITLE }

    private final Operation operation;

    public WorldGuardRegionResolver() {
        this(Operation.REGISTERED);
    }

    private WorldGuardRegionResolver(Operation operation) {
        this.operation = operation;
    }

    public static ParserDescriptor<Source, WorldGuardRegion> worldGuardRegionResolver(Operation operation) {
        return ParserDescriptor.of(new WorldGuardRegionResolver(operation), WorldGuardRegion.class);
    }

    @Override
    public @NotNull SuggestionProvider<Source> suggestionProvider() {
        return (ctx, input) -> {
            var plugin = org.bukkit.plugin.java.JavaPlugin.getPlugin(io.github.md5sha256.realty.Realty.class);
            String prefix = input.lastRemainingToken();
            return CompletableFuture.supplyAsync(() -> {
                Source source = ctx.sender();
                World world = source.stack().getLocation().getWorld();
                var manager = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
                var actor = source.source() instanceof org.bukkit.entity.Player player ? player.getUniqueId() : null;
                boolean ownerRequired = operation == Operation.OWNED || (operation == Operation.TRANSFER
                        && actor != null && !source.source().hasPermission("realty.command.transfer.others"));
                var ids = manager == null ? List.<String>of() : manager.getRegions().keySet().stream()
                        .filter(id -> !id.startsWith("__") && id.regionMatches(true, 0, prefix, 0, prefix.length()))
                        .filter(id -> !ownerRequired || (actor != null && manager.getRegions().get(id).getOwners().contains(actor)))
                        .sorted(String.CASE_INSENSITIVE_ORDER).toList();
                return new Candidates(world.getUID(), actor, ids);
            }, plugin.executorState().mainThreadExec()).thenApplyAsync(candidates -> {
                if (candidates.ids().isEmpty()) return List.<Suggestion>of();
                try (var session = plugin.database().openSession()) {
                    var mapper = session.realtyRegionMapper();
                    var allowed = new java.util.HashSet<String>();
                    if (operation == Operation.REGISTER || operation == Operation.REGISTERED
                            || operation == Operation.OWNED || operation == Operation.TRANSFER) {
                        var registered = mapper.selectRegisteredIds(candidates.world(), candidates.ids());
                        if (operation == Operation.REGISTER) {
                            allowed.addAll(candidates.ids());
                            allowed.removeAll(registered);
                        } else {
                            allowed.addAll(registered);
                        }
                    } else if (operation == Operation.BUY || operation == Operation.RENT) {
                        String state = operation == Operation.BUY ? "FOR_SALE" : "FOR_LEASE";
                        for (int offset = 0; ; offset += 256) {
                            var page = mapper.selectPageWithStateByWorld(candidates.world(), 256, offset);
                            for (var row : page) {
                                if (state.equals(row.state())) allowed.add(row.worldGuardRegionId());
                            }
                            if (page.size() < 256) break;
                        }
                    } else if (candidates.actor() != null) {
                        Integer actorPartyId = operation == Operation.TENANCY ? null
                                : session.partyMapper().findId(Party.personal(candidates.actor()));
                        if (operation != Operation.TENANCY && actorPartyId == null) {
                            return List.<Suggestion>of();
                        }
                        for (int offset = 0; ; offset += 256) {
                            var page = operation == Operation.TENANCY
                                    ? mapper.selectRegionsByTenant(candidates.actor(), 256, offset)
                                    : mapper.selectRegionsByTitleHolder(actorPartyId, 256, offset);
                            for (var row : page) {
                                if (candidates.world().equals(row.worldId())) allowed.add(row.worldGuardRegionId());
                            }
                            if (page.size() < 256) break;
                        }
                    }
                    return candidates.ids().stream().filter(allowed::contains).limit(20)
                            .map(Suggestion::suggestion).toList();
                }
            }, plugin.executorState().dbExec()).exceptionally(error -> List.of());
        };
    }

    private record Candidates(java.util.UUID world, java.util.UUID actor, List<String> ids) {}
}
