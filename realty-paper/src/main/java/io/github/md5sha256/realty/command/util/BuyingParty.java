package io.github.md5sha256.realty.command.util;

import com.mojang.brigadier.LiteralMessage;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.incendo.cloud.brigadier.suggestion.TooltipSuggestion;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Who a player buys, bids or offers for: the party {@code --as <name>} names, or the player
 * themself. Only an account or a group the player may spend for can be named; holding an admin
 * permission does not help.
 *
 * @param suggestions the accounts and groups the sender may spend for
 */
public record BuyingParty(@NotNull PartyResolver resolver,
                          @NotNull ActorContexts actors,
                          @NotNull SuggestionProvider<Source> suggestions,
                          @NotNull RealtyPaperApi api,
                          @NotNull AccessNames accessNames,
                          @NotNull PartyNames partyNames,
                          @NotNull ExecutorState executorState,
                          @NotNull MessageContainer messages) {

    private static final String FLAG = "as";

    /**
     * @param typed what to type after {@code --as} to name the party again, or {@code null} when the
     *              player named nobody
     */
    public record Chosen(@NotNull ActorContext actor, @NotNull Party party, @Nullable String typed) {
    }

    public @NotNull CommandFlag<String> flag() {
        return PartyArguments.nameFlag(FLAG, this.suggestions);
    }

    /** What the sender typed after {@code --as}, or {@code null}. */
    public static @Nullable String typed(@NotNull CommandContext<Source> ctx) {
        return ctx.flags().getValue(FLAG, null);
    }

    /**
     * Passes on, on the main thread, the party {@code typed} names and the player's context for it,
     * or tells the player why it was refused.
     *
     * @param typed the value of {@code --as}, or {@code null} for the player themself
     */
    public void resolve(@NotNull Player player, @Nullable String typed, @NotNull WorldGuardRegion region,
                        @NotNull Consumer<Chosen> onResolved) {
        Party self = Party.personal(player.getUniqueId());
        if (typed == null) {
            CompletableFuture.supplyAsync(() -> this.actors.forRegion(player, false, region, self),
                            this.executorState.dbExec())
                    .thenAcceptAsync(actor -> onResolved.accept(new Chosen(actor, self, null)),
                            this.executorState.mainThreadExec())
                    .exceptionally(ex -> reportError(player, ex));
            return;
        }
        PartyArguments.resolveNamedThen(this.resolver, this.executorState, this.messages, player, typed,
                PartyType.ALL, resolved -> {
            Party party = resolved.party();
            if (party instanceof Party.Personal && !party.equals(self)) {
                player.sendMessage(this.messages.messageFor(MessageKeys.BUY_AS_NOT_ANOTHER_PLAYER));
                return;
            }
            ActorContext actor = this.actors.forRegion(player, false, region, party);
            if (!actor.maySpend(party)) {
                player.sendMessage(notAllowed(party));
                return;
            }
            Chosen chosen = new Chosen(actor, party, resolved.name().typed());
            CompletableFuture.runAsync(() -> onResolved.accept(chosen), this.executorState.mainThreadExec())
                    .exceptionally(ex -> reportError(player, ex));
        });
    }

    /** The refusal for a party the player may not spend for. */
    public @NotNull Component notAllowed(@NotNull Party party) {
        return this.messages.messageFor(MessageKeys.BUY_AS_NOT_ALLOWED,
                Placeholder.unparsed("party", this.partyNames.display(party)));
    }

    /**
     * Replies to a player who has no winning bid to pay on the region: {@code otherwise}, or when
     * they named nobody, and the bid is one they may pay for another party, a hint that names it.
     */
    public void replyNoBidToPay(@NotNull Player player, @NotNull Chosen chosen, @NotNull WorldGuardRegion region,
                                @NotNull Component otherwise) {
        reply(player, chosen, otherwise, () -> this.api.listActiveAuctions().thenApply(auctions -> auctions.stream()
                .filter(auction -> isAt(region, auction.regionId(), auction.worldId()))
                .filter(auction -> auction.phase() == RealtyBackend.ActiveAuction.Phase.AWAITING_PAYMENT)
                .map(RealtyBackend.ActiveAuction::highestBid)
                .filter(Objects::nonNull)
                .map(bid -> bid.bidder())
                .toList()));
    }

    /**
     * As {@link #replyNoBidToPay}, for a player who has no such offer on the region.
     *
     * @param accepted whether the offer sought is one being paid, or one still waiting for an answer
     */
    public void replyNoOffer(@NotNull Player player, @NotNull Chosen chosen, @NotNull WorldGuardRegion region,
                             boolean accepted, @NotNull Component otherwise) {
        reply(player, chosen, otherwise, () -> this.api.listOfferListings().thenApply(listings -> listings.stream()
                .filter(listing -> isAt(region, listing.regionId(), listing.worldId()))
                .flatMap(listing -> listing.offers().stream())
                .filter(offer -> offer.accepted() == accepted)
                .map(InboundOfferView::offerer)
                .toList()));
    }

    private void reply(@NotNull Player player, @NotNull Chosen chosen, @NotNull Component otherwise,
                       @NotNull Supplier<CompletableFuture<List<Party>>> candidates) {
        if (chosen.typed() != null) {
            player.sendMessage(otherwise);
            return;
        }
        candidates.get()
                .thenAcceptAsync(parties -> sendHintOr(player, parties, otherwise), this.executorState.dbExec())
                .exceptionally(ex -> {
                    // The hint is an extra: without it the player still gets the ordinary reply.
                    player.sendMessage(otherwise);
                    return null;
                });
    }

    /**
     * Names the first of {@code candidates} the player may spend for, or sends {@code otherwise} when
     * there is none. Does blocking I/O: call it on the database executor.
     */
    void sendHintOr(@NotNull Player player, @NotNull List<Party> candidates, @NotNull Component otherwise) {
        ActorContext actor = this.actors.of(player, false, candidates);
        Component reply = candidates.stream()
                .filter(party -> !(party instanceof Party.Personal) && actor.maySpend(party))
                .findFirst()
                .map(party -> this.messages.messageFor(MessageKeys.BUY_AS_HINT,
                        Placeholder.unparsed("party", this.partyNames.display(party)),
                        Placeholder.unparsed("example", "--" + FLAG + " " + typedName(party))))
                .orElse(otherwise);
        player.sendMessage(reply);
    }

    /**
     * What to type to name {@code party} and no other. An account goes by its id, as a firm's name means
     * only its default account. May read a name: call it on the database executor.
     */
    public @NotNull String typedName(@NotNull Party party) {
        return switch (party) {
            case Party.Personal personal -> this.partyNames.display(personal);
            case Party.Account account -> PartyType.of(account.kind()).typedId(account.accountId());
            case Party.Group group -> PartyType.GROUP.typed(group.groupName());
        };
    }

    /** Suggests {@link #typedName}, and shows whose account it is. Call it on the database executor. */
    public @NotNull Suggestion suggestion(@NotNull Party party) {
        String typed = typedName(party);
        return party instanceof Party.Account account
                ? TooltipSuggestion.suggestion(typed, new LiteralMessage(this.accessNames.plainName(account) + ": "
                        + this.partyNames.display(account)))
                : Suggestion.suggestion(typed);
    }

    private static boolean isAt(@NotNull WorldGuardRegion region, @NotNull String regionId, @NotNull UUID worldId) {
        return region.region().getId().equalsIgnoreCase(regionId) && region.world().getUID().equals(worldId);
    }

    private @Nullable Void reportError(@NotNull Player player, @NotNull Throwable ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        player.sendMessage(this.messages.messageFor(MessageKeys.COMMON_ERROR,
                Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
        return null;
    }
}
