package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Finds whose offer a seller means. The name is matched against the plot's open offers first: the server
 * forgets the names of players who stay away, and a firm's name alone means only its default account,
 * though the offer may be from another.
 *
 * <p>A bare name means a player only, as anyone can found a firm named like one and make an offer as it.
 * An account's or a group's offer is answered by its prefixed name or its id.</p>
 */
public record OffererFinder(@NotNull RealtyPaperApi api,
                            @NotNull PartyResolver resolver,
                            @NotNull ActorContexts actors,
                            @NotNull BuyingParty buying,
                            @NotNull AccessNames accessNames,
                            @NotNull PartyNames partyNames,
                            @NotNull ExecutorState executorState,
                            @NotNull MessageContainer messages) {

    /**
     * Passes on, on the main thread, the party that {@code typed} names, or tells the seller why it was
     * refused. A name that fits no open offer is resolved as in any other command.
     */
    public void findThen(@NotNull Player seller, @NotNull WorldGuardRegion region, @NotNull String typed,
                         @NotNull Consumer<Party> onFound) {
        if (!(PartyName.parse(typed) instanceof PartyName name)) {
            resolve(seller, typed, onFound);
            return;
        }
        offerers(seller, region)
                .thenApplyAsync(offerers -> offerers.stream()
                        .filter(party -> name.fits(party, shown(party))).toList(), this.executorState.dbExec())
                .thenAccept(matches -> {
                    if (name instanceof PartyName.Bare && !matches.isEmpty()
                            && matches.stream().noneMatch(Party.Personal.class::isInstance)) {
                        seller.sendMessage(PartyArguments.message(this.messages,
                                refusal(MessageKeys.PARTY_OFFERER_NEEDS_PREFIX, name, matches)));
                    } else if (matches.size() == 1) {
                        this.executorState.mainThreadExec().execute(() -> onFound.accept(matches.getFirst()));
                    } else if (matches.isEmpty()) {
                        resolve(seller, typed, onFound);
                    } else {
                        seller.sendMessage(PartyArguments.message(this.messages, 
                                refusal(MessageKeys.PARTY_AMBIGUOUS_NAME, name, matches)));
                    }
                })
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    seller.sendMessage(this.messages.messageFor(MessageKeys.COMMON_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    /**
     * The parties with an open offer on the region, for a player who may answer one; nobody for any other
     * player, as offers are private.
     */
    @NotNull CompletableFuture<List<Party>> offerers(@NotNull Player seller, @NotNull WorldGuardRegion region) {
        return CompletableFuture.supplyAsync(() -> this.actors.forRegion(seller, false, region),
                        this.executorState.dbExec())
                .thenCompose(actor -> this.api.listOfferers(region.region().getId(), region.world().getUID(), actor))
                .thenApply(offerers -> offerers.stream().map(RealtyBackend.Placed::party).distinct().toList());
    }

    private void resolve(@NotNull Player seller, @NotNull String typed, @NotNull Consumer<Party> onFound) {
        Set<PartyType> accepted = PartyName.parse(typed) instanceof PartyName.Bare ? PartyType.PLAYERS : PartyType.ALL;
        PartyArguments.resolveThen(this.resolver, this.executorState, this.messages, seller, typed, accepted, onFound);
    }

    private @NotNull String shown(@NotNull Party party) {
        return switch (party) {
            case Party.Personal player -> this.partyNames.display(player);
            case Party.Account account -> this.accessNames.plainName(account);
            case Party.Group group -> group.groupName();
        };
    }

    private @NotNull PartyRefusal refusal(@NotNull String messageKey, @NotNull PartyName name,
                                          @NotNull List<Party> matches) {
        return new PartyRefusal(messageKey, name.shown(), Map.of(PartyPlaceholders.CHOICES,
                matches.stream().map(this.buying::typedName).collect(Collectors.joining(", "))));
    }
}
