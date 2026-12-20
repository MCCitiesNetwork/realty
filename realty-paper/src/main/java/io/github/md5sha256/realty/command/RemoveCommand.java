package io.github.md5sha256.realty.command;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.RegionOrFlagParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Handles {@code /realty remove <player|group> [region] [--group]}. With {@code --group}, the name is a
 * permission group, removed from the region's WorldGuard members as a group; no account mapping is
 * needed for that, since a member takes no contract role.
 *
 * <p>Base permission: {@code realty.command.remove}.
 * Acting on another player's region additionally requires {@code realty.command.remove.others}.</p>
 */
public record RemoveCommand(@NotNull Server server, @NotNull RegionRights rights, @NotNull ExecutorState executorState,
                         @NotNull MessageContainer messages) implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("remove")
                .permission("realty.command.remove")
                .required("player", StringParser.stringParser(), playerSuggestions())
                // The region steps aside for --group, which Cloud reads only after the last argument.
                .optional("region", RegionOrFlagParser.regionOrFlag())
                .flag(CommandFlag.builder("group"))
                .handler(this::execute)
                .build();
    }

    private @NotNull SuggestionProvider<Source> playerSuggestions() {
        return (ctx, input) -> CompletableFuture.completedFuture(
                server.getOnlinePlayers().stream()
                        .filter(p -> !(ctx.sender().source() instanceof Player viewer) || viewer.canSee(p))
                        .filter(p -> p.getName().regionMatches(true, 0, input.lastRemainingToken(), 0, input.lastRemainingToken().length()))
                        .limit(20)
                        .map(Player::getName)
                        .map(Suggestion::suggestion)
                        .toList()
        );
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        String playerOrGroup = ctx.get("player");
        boolean isGroup = ctx.flags().isPresent("group");
        WorldGuardRegion region = ctx.<Optional<WorldGuardRegion>>optional("region")
                .flatMap(Function.identity())
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        if (!(sender instanceof Player player) || sender.hasPermission("realty.command.remove.others")) {
            remove(sender, region, playerOrGroup, isGroup);
            return;
        }
        // WorldGuard counts a player in an owner group as an owner, so ask it and not the list.
        boolean ownsInWorldGuard = region.region().isOwner(WorldGuardPlugin.inst().wrapPlayer(player));
        rights.may(player, region, ownsInWorldGuard, RegionRights.Tier.MANAGE).thenAcceptAsync(may -> {
            if (!may) {
                sender.sendMessage(messages.messageFor(MessageKeys.REMOVE_NO_PERMISSION));
                return;
            }
            remove(sender, region, playerOrGroup, isGroup);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    private void remove(@NotNull CommandSender sender, @NotNull WorldGuardRegion region,
                     @NotNull String playerOrGroup, boolean isGroup) {
        ProtectedRegion protectedRegion = region.region();
        if (isGroup) {
            protectedRegion.getMembers().removeGroup(playerOrGroup);
        } else {
            OfflinePlayer target = server.getOfflinePlayer(playerOrGroup);
            protectedRegion.getMembers().removePlayer(target.getUniqueId());
        }
        sender.sendMessage(messages.messageFor(MessageKeys.REMOVE_SUCCESS,
                Placeholder.unparsed("target", playerOrGroup),
                Placeholder.unparsed("region", protectedRegion.getId())));
    }

}
