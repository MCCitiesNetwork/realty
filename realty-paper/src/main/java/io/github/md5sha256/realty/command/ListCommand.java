package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.DurationFormatter;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.command.util.PartyArguments;
import io.github.md5sha256.realty.command.util.PartyName;
import io.github.md5sha256.realty.command.util.PartyNameParser;
import io.github.md5sha256.realty.command.util.PartyResolver;
import io.github.md5sha256.realty.command.util.PartyType;
import io.github.md5sha256.realty.command.util.RegionOrFlagParser;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.PlayerSource;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Handles {@code /realty list [owned|authority|landlord|rented] [name] [--page <n>]} and
 * {@code /realty me}.
 *
 * <p>Without a name the sender's own regions are listed. A name is a player, an account or a mapped
 * group, resolved as every other command resolves a party, so {@code gov:Interior} or
 * {@code "Acme Inc."} work here too. Flags come after the name.</p>
 *
 * <p>Permission: {@code realty.command.list}.</p>
 */
public record ListCommand(
        @NotNull RealtyPaperApi api,
        @NotNull PartyResolver partyResolver,
        @NotNull SuggestionProvider<Source> partySuggestions,
        @NotNull ExecutorState executorState,
        @NotNull MessageContainer messages,
        @NotNull PartyNames partyNames
) implements CustomCommandBean {

    private static final int PAGE_SIZE = 10;

    /**
     * The parts of a listing, in the order one page offset runs over them. {@code literal} is the
     * word that picks the part in the command; {@code labelKey} names the part in the listing.
     */
    enum Category {
        /** The freeholds whose title the party holds. */
        OWNED("owned", MessageKeys.LIST_LABEL_OWNED),
        /** The freeholds whose authority the party is. */
        AUTHORITY("authority", MessageKeys.LIST_LABEL_AUTHORITY),
        /** The leaseholds the party lets as their landlord. */
        LANDLORD("landlord", MessageKeys.LIST_LABEL_LANDLORD),
        /** The leaseholds the party rents. */
        RENTED("rented", MessageKeys.LIST_LABEL_RENTED);

        final @NotNull String literal;
        final @NotNull String labelKey;

        Category(@NotNull String literal, @NotNull String labelKey) {
            this.literal = literal;
            this.labelKey = labelKey;
        }
    }

    private static final CommandFlag<Integer> PAGE_FLAG =
            CommandFlag.<Source>builder("page")
                    .withComponent(IntegerParser.integerParser(1))
                    .build();

    /**
     * Who is listed, and the name the page links repeat, from {@link #linkName}.
     *
     * @param playerName how the sender is shown when listing their own regions; {@code null} when a
     *                   name was given, whose display form is looked up off the main thread
     */
    private record Target(@NotNull Party party, @Nullable String playerName,
                          @Nullable String name) {}

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        var base = builder
                .literal("list")
                .permission("realty.command.list");
        var meProxy = builder.literal("me")
                .senderType(PlayerSource.class)
                .permission("realty.command.list")
                .flag(PAGE_FLAG)
                .handler(ctx -> {
                    Player player = ctx.sender().source();
                    int page = ctx.flags().getValue(PAGE_FLAG, 1);
                    listRegions(player, new Target(Party.personal(player.getUniqueId()), player.getName(),
                            null), null, page);
                })
                .build();
        List<Command<? extends Source>> commands = new ArrayList<>();
        commands.add(meProxy);
        commands.add(withName(base).handler(ctx -> execute(ctx, null)).build());
        for (Category category : Category.values()) {
            commands.add(withName(base.literal(category.literal)).handler(ctx -> execute(ctx, category)).build());
        }
        return commands;
    }

    /**
     * The optional name, then the flags. The name steps aside for a flag, so that
     * {@code /realty list --page 2} lists the sender instead of looking for a player called
     * {@code --page}.
     */
    private @NotNull Command.Builder<Source> withName(@NotNull Command.Builder<Source> builder) {
        return builder
                .optional("name", RegionOrFlagParser.of(PartyNameParser.<Source>partyName()), partySuggestions)
                .flag(PAGE_FLAG);
    }

    private void execute(@NotNull CommandContext<Source> ctx, @Nullable Category category) {
        CommandSender sender = ctx.sender().source();
        int page = ctx.flags().getValue(PAGE_FLAG, 1);
        String name = ctx.<Optional<String>>optional("name").flatMap(Function.identity()).orElse(null);
        if (name == null) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(messages.messageFor(MessageKeys.LIST_PLAYERS_ONLY));
                return;
            }
            listRegions(sender, new Target(Party.personal(player.getUniqueId()), player.getName(),
                    null), category, page);
            return;
        }
        PartyArguments.resolveThen(partyResolver, executorState, messages, sender, name, PartyType.ALL, party ->
                listRegions(sender, new Target(party, null, linkName(party, name)), category, page));
    }

    /**
     * A player by name; an account or a group in its display form, such as {@code Mint (system)}.
     * Looking that up may ask Treasury, so call it only off the main thread.
     */
    private @NotNull String shownName(@NotNull Target target) {
        return target.playerName() != null ? target.playerName() : partyNames.display(target.party());
    }

    private void listRegions(@NotNull CommandSender sender, @NotNull Target target,
                             @Nullable Category category, int page) {
        if (category == null) {
            listAll(sender, target, page);
        } else {
            listCategory(sender, target, category, page);
        }
    }

    private void listAll(@NotNull CommandSender sender, @NotNull Target target, int page) {
        int globalOffset = (page - 1) * PAGE_SIZE;
        // The callbacks look up names and leases, so they stay on the database executor.
        api.listRegions(target.party(), PAGE_SIZE, globalOffset).thenAcceptAsync(result -> {
            String shownName = shownName(target);
            int totalCount = result.totalCount();
            if (totalCount == 0) {
                sender.sendMessage(messages.messageFor(MessageKeys.LIST_NO_REGIONS,
                        Placeholder.unparsed("player", shownName)));
                return;
            }

            int totalPages = (totalCount + PAGE_SIZE - 1) / PAGE_SIZE;
            if (page > totalPages) {
                sender.sendMessage(messages.messageFor(MessageKeys.LIST_INVALID_PAGE,
                        Placeholder.unparsed("page", String.valueOf(page)),
                        Placeholder.unparsed("total", String.valueOf(totalPages))));
                return;
            }

            TextComponent.Builder builder = Component.text();
            builder.append(header(messages, shownName));
            appendCategory(builder, Category.OWNED, result.owned());
            appendCategory(builder, Category.AUTHORITY, result.authority());
            appendCategory(builder, Category.LANDLORD, result.landlord());
            appendRentedCategory(builder, result.rented());
            appendFooter(builder, target, null, page, totalPages);
            sender.sendMessage(builder.build());
        }, executorState.dbExec()).exceptionally(ex -> {
            sender.sendMessage(messages.messageFor(MessageKeys.LIST_ERROR,
                    Placeholder.unparsed("error", String.valueOf(ex.getMessage()))));
            return null;
        });
    }

    private void listCategory(@NotNull CommandSender sender, @NotNull Target target,
                              @NotNull Category category, int page) {
        int offset = (page - 1) * PAGE_SIZE;
        var future = switch (category) {
            case OWNED -> api.listOwnedRegions(target.party(), PAGE_SIZE, offset);
            case AUTHORITY -> api.listAuthorityRegions(target.party(), PAGE_SIZE, offset);
            case LANDLORD -> api.listLandlordRegions(target.party(), PAGE_SIZE, offset);
            case RENTED -> api.listRentedRegions(target.party(), PAGE_SIZE, offset);
        };

        future.thenAcceptAsync(result -> {
            String shownName = shownName(target);
            if (result.totalCount() == 0) {
                sender.sendMessage(messages.messageFor(MessageKeys.LIST_NO_REGIONS,
                        Placeholder.unparsed("player", shownName)));
                return;
            }

            int totalPages = (result.totalCount() + PAGE_SIZE - 1) / PAGE_SIZE;
            if (page > totalPages) {
                sender.sendMessage(messages.messageFor(MessageKeys.LIST_INVALID_PAGE,
                        Placeholder.unparsed("page", String.valueOf(page)),
                        Placeholder.unparsed("total", String.valueOf(totalPages))));
                return;
            }

            TextComponent.Builder builder = Component.text();
            builder.append(header(messages, shownName));
            if (category == Category.RENTED) {
                appendRentedCategory(builder, result.regions());
            } else {
                appendCategory(builder, category, result.regions());
            }
            appendFooter(builder, target, category.literal, page, totalPages);
            sender.sendMessage(builder.build());
        }, executorState.dbExec()).exceptionally(ex -> {
            sender.sendMessage(messages.messageFor(MessageKeys.LIST_ERROR,
                    Placeholder.unparsed("error", String.valueOf(ex.getMessage()))));
            return null;
        });
    }

    private void appendCategory(@NotNull TextComponent.Builder builder, @NotNull Category category,
                                @NotNull List<RealtyRegionEntity> regions) {
        if (regions.isEmpty()) {
            return;
        }
        builder.appendNewline()
                .append(categoryHeading(messages, category));
        for (RealtyRegionEntity region : regions) {
            builder.appendNewline()
                    .append(parseMiniMessage(MessageKeys.LIST_ENTRY,
                            "<region>",
                            region.worldGuardRegionId()));
        }
    }

    /**
     * Appends rented regions with time-left info. Calls
     * {@link RealtyPaperApi#getLeaseholdContract} via {@code .join()} for each region.
     * This is safe because the callback runs on the db executor thread.
     */
    private void appendRentedCategory(@NotNull TextComponent.Builder builder,
                                      @NotNull List<RealtyRegionEntity> regions) {
        if (regions.isEmpty()) {
            return;
        }
        builder.appendNewline()
                .append(categoryHeading(messages, Category.RENTED));
        for (RealtyRegionEntity region : regions) {
            LeaseholdContractEntity leasehold = api.getLeaseholdContract(
                    region.worldGuardRegionId(), region.worldId()).join();
            String timeLeft = DurationFormatter.formatTimeLeft(leasehold != null ? leasehold.endDate() : null);
            builder.appendNewline()
                    .append(parseMiniMessage(
                            MessageKeys.LIST_RENTED_ENTRY,
                            "<region>", region.worldGuardRegionId(),
                            "<time_left>", timeLeft
                    ));
        }
    }

    private void appendFooter(@NotNull TextComponent.Builder builder, @NotNull Target target,
                              @Nullable String category, int page, int totalPages) {
        Component previousComponent = page > 1
                ? buildNavComponent(MessageKeys.LIST_PREVIOUS, target, category, page - 1)
                : Component.empty();
        Component nextComponent = page < totalPages
                ? buildNavComponent(MessageKeys.LIST_NEXT, target, category, page + 1)
                : Component.empty();
        builder.appendNewline()
                .append(messages.messageFor(MessageKeys.LIST_FOOTER,
                        Placeholder.unparsed("page", String.valueOf(page)),
                        Placeholder.unparsed("total", String.valueOf(totalPages)),
                        Placeholder.component("previous", previousComponent),
                        Placeholder.component("next", nextComponent)));
    }

    private @NotNull Component buildNavComponent(@NotNull String key, @NotNull Target target,
                                                 @Nullable String category, int targetPage) {
        return pageLink(messages, key, category, target.name(), targetPage);
    }

    /** The line above the regions of one part, such as {@code Freehold authority:}. */
    static @NotNull Component categoryHeading(@NotNull MessageContainer messages, @NotNull Category category) {
        return messages.messageFor(MessageKeys.LIST_CATEGORY,
                Placeholder.component("label", messages.messageFor(category.labelKey)));
    }

    /**
     * The header naming whose regions are listed. The name may be an account's display name, which
     * its owner chooses, so it is shown as text and never parsed.
     */
    static @NotNull Component header(@NotNull MessageContainer messages, @NotNull String shownName) {
        return messages.messageFor(MessageKeys.LIST_HEADER, Placeholder.unparsed("player", shownName));
    }

    /**
     * The name a page link repeats: the party already found, in a form that one lookup finds again,
     * rather than what was typed, which may be a bare name that every type is searched for.
     *
     * @param typed what the sender typed, which named {@code party}
     */
    static @NotNull String linkName(@NotNull Party party, @NotNull String typed) {
        return switch (party) {
            case Party.Account account -> PartyType.of(account.kind()).typedId(account.accountId());
            case Party.Group group -> PartyType.GROUP.typed(group.groupName());
            // A player is named by name, which is the name the sender typed, with or without plr:.
            case Party.Personal _ -> PartyName.parse(typed) instanceof PartyName name
                    ? PartyType.PLAYER.typed(name.shown())
                    : typed;
        };
    }

    /** A page link repeats the name, prefix and quotes included; flags follow the name. */
    static @NotNull Component pageLink(@NotNull MessageContainer messages, @NotNull String key,
                                       @Nullable String category, @Nullable String name,
                                       int targetPage) {
        StringBuilder command = new StringBuilder("/realty list");
        if (category != null) {
            command.append(' ').append(category);
        }
        if (name != null) {
            command.append(' ').append(name);
        }
        command.append(" --page ").append(targetPage);
        // A player's or a group's name goes into the click event as plain text.
        return messages.commandLink(key, command.toString());
    }

    private @NotNull Component parseMiniMessage(@NotNull String key,
                                                @NotNull String... replacements) {
        String raw = messages.miniMessageFormattedFor(key);
        for (int i = 0; i < replacements.length; i += 2) {
            raw = raw.replace(replacements[i], replacements[i + 1]);
        }
        return messages.deserializeRaw(raw);
    }

}
