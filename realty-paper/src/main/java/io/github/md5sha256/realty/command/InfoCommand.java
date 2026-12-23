package io.github.md5sha256.realty.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.util.DateFormatter;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.CurrencyFormatter;
import io.github.md5sha256.realty.api.DurationFormatter;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.ConfigRegionTag;
import io.github.md5sha256.realty.settings.RealtyTags;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Handles {@code /realty info [region]}.
 *
 * <p>When the region argument is omitted, falls back to the WorldGuard region
 * at the player's current location.</p>
 *
 * <p>Permission: {@code realty.command.info}.</p>
 */
public record InfoCommand(@NotNull RealtyPaperApi api,
                          @NotNull AtomicReference<Settings> settings,
                          @NotNull Database database,
                          @NotNull AtomicReference<RealtyTags> realtyTags,
                          @NotNull MessageContainer messages,
                          @NotNull PartyNames partyNames,
                          @NotNull RealtyBackend backend,
                          @NotNull AccessNames accessNames,
                          @NotNull Logger logger) implements CustomCommandBean.Single {

    /**
     * The region's fees, or none when they cannot be looked up: the fees line is one line of the
     * info, and a failure there must not cost the player the rest of it.
     */
    static @NotNull CompletableFuture<List<RealtyBackend.FeeListing>> feesOrNone(
            @NotNull CompletableFuture<List<RealtyBackend.FeeListing>> fees, @NotNull Logger logger) {
        return fees.exceptionally(ex -> {
            logger.log(Level.FINE, "Could not list the fees for /realty info; showing none", ex);
            return List.of();
        });
    }

    /**
     * Who was let in: the players and permission groups added by name, then the entries as typed. A
     * player an entry let in is shown only through it.
     *
     * @param recorded the players let in by an entry
     */
    static @NotNull String members(@NotNull Set<UUID> players, @NotNull Set<String> groups,
                                   @NotNull Set<UUID> recorded, @NotNull List<String> entries,
                                   @NotNull Function<UUID, String> playerNames) {
        List<String> shown = new ArrayList<>();
        players.stream().filter(player -> !recorded.contains(player)).map(playerNames).forEach(shown::add);
        groups.stream().map(PartyNames::group).forEach(shown::add);
        shown.addAll(entries);
        return shown.isEmpty() ? "None" : String.join(", ", shown);
    }

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("info")
                .permission("realty.command.info")
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        // WorldGuard is read on the main thread
        Set<UUID> memberPlayers = Set.copyOf(region.region().getMembers().getUniqueIds());
        Set<String> memberGroups = Set.copyOf(region.region().getMembers().getGroups());

        api.getRegionInfo(regionId, worldId).thenCombine(feesOrNone(api.listFees(region), logger), FeesAndInfo::new).thenAccept(both -> {
            RealtyBackend.RegionInfo info = both.info();
            TextComponent.Builder builder = Component.text();
            builder.append(messages.messageFor(MessageKeys.INFO_HEADER,
                    Placeholder.unparsed("region", regionId)));

            FreeholdContractEntity freehold = info.freehold();
            LeaseholdContractEntity leasehold = info.leasehold();
            boolean hasAuction = info.auction() != null;

            if (freehold == null && leasehold == null && !hasAuction) {
                builder.appendNewline()
                        .append(messages.messageFor(MessageKeys.INFO_NO_CONTRACTS));
                sender.sendMessage(builder.build());
                return;
            }

            RealtyBackend.PlotAccessState access = backend.plotAccess(regionId, worldId);
            String membersStr = members(memberPlayers, memberGroups, access.recorded(),
                    access.entries().stream().map(accessNames::typed).toList(), partyNames::display);

            if (freehold != null) {
                appendFreeholdInfo(builder, freehold, info.lastSoldPrice(), membersStr);
                builder.appendNewline()
                        .append(messages.messageFor(MessageKeys.INFO_FEES,
                                Placeholder.component("fees", feesOnSale(messages, both.fees()))));
                builder.appendNewline()
                        .append(messages.messageFor(MessageKeys.INFO_AUCTION_ACTIVE,
                                Placeholder.unparsed("has_auction", hasAuction ? "Yes" : "No")));
            }

            if (leasehold != null) {
                appendLeaseholdInfo(builder, leasehold, membersStr);
            }

            try (SqlSessionWrapper session = database.openSession(true)) {
                List<String> tags = session.regionTagMapper().selectTagIdsByRegionId(regionId, worldId);
                Component tagsComponent = buildTagsComponent(tags);
                builder.appendNewline()
                        .append(messages.messageFor(MessageKeys.INFO_TAGS,
                                Placeholder.component("tags", tagsComponent)));
            }

            sender.sendMessage(builder.build());
        }).exceptionally(ex -> {
            ex.printStackTrace();
            sender.sendMessage(messages.messageFor(MessageKeys.INFO_ERROR,
                    Placeholder.unparsed("error", String.valueOf(ex.getMessage()))));
            return null;
        });
    }

    private record FeesAndInfo(@NotNull RealtyBackend.RegionInfo info,
                               @NotNull List<RealtyBackend.FeeListing> fees) {}

    /**
     * The "Fees on sale" text: each fee with its rate and who pays it, such as
     * {@code townville-levy 2–8% by plots held (buyer pays)}, or "None".
     */
    static @NotNull Component feesOnSale(@NotNull MessageContainer messages,
                                         @NotNull List<RealtyBackend.FeeListing> fees) {
        if (fees.isEmpty()) {
            return messages.messageFor(MessageKeys.INFO_FEES_NONE);
        }
        TextComponent.Builder builder = Component.text();
        for (int i = 0; i < fees.size(); i++) {
            RealtyBackend.FeeListing fee = fees.get(i);
            if (i > 0) {
                builder.append(Component.text(", "));
            }
            builder.append(messages.messageFor(
                    fee.approved() ? MessageKeys.INFO_FEE_ENTRY : MessageKeys.INFO_FEE_ENTRY_PENDING,
                    Placeholder.unparsed("source", fee.source()),
                    Placeholder.unparsed("rate", fee.rate()),
                    Placeholder.unparsed("side", FeeCommandGroup.sideName(fee.side()))));
        }
        return builder.build();
    }

    private void appendFreeholdInfo(@NotNull TextComponent.Builder builder,
                                @NotNull FreeholdContractEntity freehold,
                                @Nullable Double lastSoldPrice,
                                @NotNull String membersStr) {
        String titleHolder = freehold.titleHolder().map(partyNames::display).orElse("N/A");
        String authority = partyNames.display(freehold.authority());

        if (freehold.price() != null) {
            builder.appendNewline()
                    .append(messages.messageFor(MessageKeys.INFO_FOR_SALE,
                            Placeholder.unparsed("title_holder", titleHolder),
                            Placeholder.unparsed("authority", authority),
                            Placeholder.unparsed("price", CurrencyFormatter.format(freehold.price()))));
        } else {
            String lastSold = lastSoldPrice != null ? CurrencyFormatter.format(lastSoldPrice) : "N/A";
            builder.appendNewline()
                    .append(messages.messageFor(MessageKeys.INFO_SOLD,
                            Placeholder.unparsed("title_holder", titleHolder),
                            Placeholder.unparsed("members", membersStr),
                            Placeholder.unparsed("authority", authority),
                            Placeholder.unparsed("last_sold_price", lastSold)));
        }
    }

    private @NotNull Component buildTagsComponent(@NotNull List<String> tagIds) {
        if (tagIds.isEmpty()) {
            return Component.text("None");
        }
        RealtyTags tags = realtyTags.get();
        TextComponent.Builder tagsBuilder = Component.text();
        for (int i = 0; i < tagIds.size(); i++) {
            if (i > 0) {
                tagsBuilder.append(Component.text(", "));
            }
            String tagId = tagIds.get(i);
            ConfigRegionTag configTag = tags.get(tagId);
            tagsBuilder.append(configTag != null ? configTag.tagDisplayName() : Component.text(tagId));
        }
        return tagsBuilder.build();
    }

    private void appendLeaseholdInfo(@NotNull TextComponent.Builder builder,
                                     @NotNull LeaseholdContractEntity leasehold,
                                     @NotNull String membersStr) {
        String tenant = leasehold.tenantId() != null ? partyNames.display(leasehold.tenantId()) : "N/A";
        String extensions;
        if (leasehold.maxExtensions() != null) {
            extensions = (leasehold.currentMaxExtensions() == null ? 0 : leasehold.currentMaxExtensions())
                    + "/" + leasehold.maxExtensions();
        } else {
            extensions = "unlimited";
        }

        builder.appendNewline()
                .append(messages.messageFor(MessageKeys.INFO_LEASEHOLD,
                        Placeholder.unparsed("landlord", partyNames.display(leasehold.landlord())),
                        Placeholder.unparsed("members", membersStr),
                        Placeholder.unparsed("tenant", tenant),
                        Placeholder.unparsed("price", CurrencyFormatter.format(leasehold.price())),
                        Placeholder.unparsed("duration",
                                DurationFormatter.format(Duration.ofSeconds(leasehold.durationSeconds()))),
                        Placeholder.unparsed("start_date", leasehold.startDate() != null
                                ? DateFormatter.format(settings.get().dateFormat(), leasehold.startDate())
                                : "N/A"),
                        Placeholder.unparsed("end_date", leasehold.endDate() != null
                                ? DateFormatter.format(settings.get().dateFormat(), leasehold.endDate())
                                : "N/A"),
                        Placeholder.unparsed("time_left", DurationFormatter.formatTimeLeft(leasehold.endDate())),
                        Placeholder.unparsed("extensions", extensions)));
    }

}
