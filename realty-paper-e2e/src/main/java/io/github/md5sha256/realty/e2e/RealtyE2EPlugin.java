package io.github.md5sha256.realty.e2e;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.economy.BusinessFirmStaff;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Test-only hooks for Realty's live-server tests, as the {@code rte} command. Every reply is one
 * line of plain text, read back over RCON by the specs.
 *
 * <p>Setup goes through {@link RealtyPaperApi}, the same calls Realty's own commands make, so
 * the specs need no player to stand at a sign. Work that finishes later (a region registered, a
 * sign placed) is started by one command and read back by {@code rte await <key>}: RCON only
 * returns what a command says while it runs.</p>
 *
 * <p>Nothing here reads Realty's internals: what the specs check is what the world and the
 * database show.</p>
 */
public final class RealtyE2EPlugin extends JavaPlugin implements Listener {

    /** The authority every test freehold is registered under. Never a real player. */
    private static final UUID AUTHORITY = UUID.fromString("00000000-0000-0000-0000-00000000e2e0");
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final Map<String, CompletableFuture<String>> pending = new ConcurrentHashMap<>();
    private long chunkLoads;
    /** Ticks in which at least one chunk loaded; Realty reads a tick's chunks together. */
    private long ticksWithLoads;
    private int lastLoadTick = -1;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register("rte", "Realty live-test hooks", new Command()));
    }

    @EventHandler
    public void onChunkLoad(@NotNull ChunkLoadEvent event) {
        this.chunkLoads++;
        int tick = getServer().getCurrentTick();
        if (tick != this.lastLoadTick) {
            this.lastLoadTick = tick;
            this.ticksWithLoads++;
        }
    }

    private @Nullable RealtyPaperApi api() {
        RegisteredServiceProvider<RealtyPaperApi> registration =
                getServer().getServicesManager().getRegistration(RealtyPaperApi.class);
        return registration == null ? null : registration.getProvider();
    }

    private @NotNull World world() {
        World world = getServer().getWorlds().getFirst();
        if (world == null) {
            throw new IllegalStateException("no world");
        }
        return world;
    }

    private @NotNull RegionManager regionManager(@NotNull World world) {
        RegionManager manager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                .get(BukkitAdapter.adapt(world));
        if (manager == null) {
            throw new IllegalStateException("WorldGuard has no region manager for " + world.getName());
        }
        return manager;
    }

    private @Nullable WorldGuardRegion region(@NotNull String id) {
        World world = world();
        ProtectedRegion region = regionManager(world).getRegion(id);
        return region == null ? null : new WorldGuardRegion(region, world);
    }

    /** Starts {@code work} under {@code key}, for {@code rte await} to read; its result is a one-line string. */
    private <T> @NotNull String track(@NotNull String key, @NotNull CompletableFuture<T> work) {
        this.pending.put(key, work.handle((result, error) -> error != null
                ? "error " + error
                : String.valueOf(result)));
        return "queued=" + key;
    }

    private final class Command implements BasicCommand {

        @Override
        public void execute(@NotNull CommandSourceStack source, @NotNull String @NotNull [] args) {
            CommandSender sender = source.getSender();
            String reply;
            try {
                reply = args.length == 0 ? "usage: rte <subcommand>" : run(args);
            } catch (RuntimeException ex) {
                reply = "error=" + ex;
            }
            sender.sendMessage(reply);
        }

        @Override
        public @Nullable String permission() {
            return "realty.e2e";
        }

        private @NotNull String run(@NotNull String[] args) {
            return switch (args[0]) {
                // Whether Realty finished enabling: it registers its API last.
                case "ping" -> "realty=" + (api() != null);
                case "wgregion" -> createWorldGuardRegion(args[1], Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                        Integer.parseInt(args[4]), Integer.parseInt(args[5]));
                case "region" -> createRegion(args[1], Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                        Integer.parseInt(args[4]), Integer.parseInt(args[5]));
                case "sign" -> placeSign(args[1], Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                        Integer.parseInt(args[4]));
                case "delete" -> deleteRegion(args[1]);
                case "firm" -> createFirm(UUID.fromString(args[1]), String.join(" ", List.of(args).subList(2, args.length)));
                case "hire" -> changeStaff("hire", "hired", args);
                case "fire" -> changeStaff("fire", "fired", args);
                case "firmstaff" -> firmStaff(Integer.parseInt(args[1]));
                case "await" -> {
                    CompletableFuture<String> work = pending.get(args[1]);
                    if (work == null) {
                        yield "state=unknown";
                    }
                    yield work.isDone() ? "state=done result=" + work.join() : "state=pending";
                }
                case "lines" -> lines(Integer.parseInt(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
                case "blank" -> blank(Integer.parseInt(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
                case "unload" -> "unloaded=" + world().unloadChunk(Integer.parseInt(args[1]), Integer.parseInt(args[2]), true);
                case "loaded" -> "loaded=" + world().isChunkLoaded(Integer.parseInt(args[1]), Integer.parseInt(args[2]));
                case "chunkloads" -> "chunkloads=" + chunkLoads + " ticks=" + ticksWithLoads;
                case "people" -> people(args[1]);
                case "world" -> "world=" + world().getUID();
                case "block" -> "block=" + world().getBlockAt(Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                        Integer.parseInt(args[3])).getType();
                case "floor" -> floor(Integer.parseInt(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
                default -> "unknown subcommand " + args[0];
            };
        }

        /** A WorldGuard region over the whole height, which Realty does not know, for a command to register. */
        private @NotNull String createWorldGuardRegion(@NotNull String id, int x1, int z1, int x2, int z2) {
            World world = world();
            regionManager(world).addRegion(new ProtectedCuboidRegion(id,
                    BlockVector3.at(x1, world.getMinHeight(), z1), BlockVector3.at(x2, world.getMaxHeight() - 1, z2)));
            return "wgregion=" + id;
        }

        /** A cuboid WorldGuard region over the whole height, registered as a Realty freehold for sale. */
        private @NotNull String createRegion(@NotNull String id, int x1, int z1, int x2, int z2) {
            World world = world();
            ProtectedCuboidRegion region = new ProtectedCuboidRegion(id,
                    BlockVector3.at(x1, world.getMinHeight(), z1), BlockVector3.at(x2, world.getMaxHeight() - 1, z2));
            regionManager(world).addRegion(region);
            RealtyPaperApi api = api();
            if (api == null) {
                return "error=realty not enabled";
            }
            return track("region:" + id, api.createFreehold(new WorldGuardRegion(region, world), 1000.0,
                    Party.personal(AUTHORITY), (Party) null).thenApply(result -> result.getClass().getSimpleName()));
        }

        /**
         * A firm made through Business's API, for a name with a space: {@code /firm create} takes one
         * word. By reflection, so that this plugin builds without Business. Business reads and writes
         * its database here, so this runs off the main thread.
         */
        private @NotNull String createFirm(@NotNull UUID owner, @NotNull String name) {
            return track("firm:" + owner, CompletableFuture.supplyAsync(() -> {
                try {
                    Class<?> apiType = getServer().getServicesManager().getKnownServices().stream()
                            .filter(type -> type.getName().equals("io.paradaux.business.api.BusinessApi"))
                            .findFirst()
                            .orElseThrow(() -> new IllegalStateException("Business is not installed"));
                    Object api = getServer().getServicesManager().load(apiType);
                    Method firms = apiType.getMethod("firms");
                    firms.getReturnType().getMethod("createFirm", String.class, UUID.class)
                            .invoke(firms.invoke(api), name, owner);
                    return "created";
                } catch (InvocationTargetException ex) {
                    return "failed: " + ex.getCause();
                } catch (ReflectiveOperationException ex) {
                    return "failed: " + ex;
                }
            }));
        }

        /**
         * Calls Business's {@code hire} or {@code fire} with the firm, the player and who does it, by
         * reflection as {@link #createFirm} does, and off the main thread.
         */
        private @NotNull String changeStaff(@NotNull String method, @NotNull String done, @NotNull String[] args) {
            int firmId = Integer.parseInt(args[1]);
            UUID player = UUID.fromString(args[2]);
            UUID actor = UUID.fromString(args[3]);
            return track(method + ":" + player, CompletableFuture.supplyAsync(() -> {
                try {
                    Class<?> apiType = getServer().getServicesManager().getKnownServices().stream()
                            .filter(type -> type.getName().equals("io.paradaux.business.api.BusinessApi"))
                            .findFirst()
                            .orElseThrow(() -> new IllegalStateException("Business is not installed"));
                    Object api = getServer().getServicesManager().load(apiType);
                    Method staff = apiType.getMethod("staff");
                    staff.getReturnType().getMethod(method, int.class, UUID.class, UUID.class)
                            .invoke(staff.invoke(api), firmId, player, actor);
                    return done;
                } catch (InvocationTargetException ex) {
                    return "failed: " + ex.getCause();
                } catch (ReflectiveOperationException ex) {
                    return "failed: " + ex;
                }
            }));
        }

        /** What Realty's own class reads from Business for an account. Business does I/O here. */
        private @NotNull String firmStaff(int accountId) {
            return track("firmstaff:" + accountId, CompletableFuture.supplyAsync(() ->
                    new BusinessFirmStaff(getServer()).forAccount(accountId).toString()));
        }

        /** Puts a sign block down and registers it with Realty for the region. Loads the chunk if it must. */
        private @NotNull String placeSign(@NotNull String regionId, int x, int y, int z) {
            WorldGuardRegion region = region(regionId);
            RealtyPaperApi api = api();
            if (region == null || api == null) {
                return "error=no region " + regionId + " or realty not enabled";
            }
            World world = world();
            world.getBlockAt(x, y - 1, z).setType(Material.STONE);
            world.getBlockAt(x, y, z).setType(Material.OAK_SIGN);
            return track("sign:" + x + "," + y + "," + z, api.placeSign(region, world.getUID(), x, y, z)
                    .thenApply(result -> result.getClass().getSimpleName()));
        }

        private @NotNull String deleteRegion(@NotNull String regionId) {
            WorldGuardRegion region = region(regionId);
            RealtyPaperApi api = api();
            if (region == null || api == null) {
                return "error=no region " + regionId + " or realty not enabled";
            }
            // With its WorldGuard region, so nothing but Realty's sign cache stands between a
            // player and the sign editor afterwards.
            return track("delete:" + regionId, api.deleteRegion(region, true)
                    .thenApply(result -> result.getClass().getSimpleName()));
        }

        /** Who WorldGuard lists on the region: the owners, the owner groups and the members. */
        private @NotNull String people(@NotNull String regionId) {
            ProtectedRegion region = regionManager(world()).getRegion(regionId);
            if (region == null) {
                return "error=no region " + regionId;
            }
            return "owners=" + sorted(region.getOwners().getUniqueIds())
                    + " ownerGroups=" + sorted(region.getOwners().getGroups())
                    + " members=" + sorted(region.getMembers().getUniqueIds())
                    + " memberGroups=" + sorted(region.getMembers().getGroups());
        }

        private static @NotNull String sorted(@NotNull Collection<?> names) {
            return names.stream().map(String::valueOf).sorted().collect(Collectors.joining(","));
        }

        /** The front lines as plain text, joined by '|'. Never loads the chunk. */
        private @NotNull String lines(int x, int y, int z) {
            World world = world();
            if (!world.isChunkLoaded(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
                return "loaded=false";
            }
            Block block = world.getBlockAt(x, y, z);
            if (!(block.getState(false) instanceof Sign sign)) {
                return "loaded=true sign=false";
            }
            SignSide front = sign.getSide(Side.FRONT);
            List<String> lines = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                lines.add(PLAIN.serialize(front.line(i)));
            }
            return "loaded=true sign=true lines=" + String.join("|", lines);
        }

        /** A 7x7 stone floor at y - 1 around (x, z), for a bot to stand on. Loads the chunks if it must. */
        private @NotNull String floor(int x, int y, int z) {
            World world = world();
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.STONE);
                }
            }
            return "floor=true";
        }

        /** Clears the sign's front, as if it had never been drawn. */
        private @NotNull String blank(int x, int y, int z) {
            if (!(world().getBlockAt(x, y, z).getState(false) instanceof Sign sign)) {
                return "error=not a sign";
            }
            SignSide front = sign.getSide(Side.FRONT);
            for (int i = 0; i < 4; i++) {
                front.line(i, Component.empty());
            }
            sign.update();
            return "blanked=true";
        }
    }
}
