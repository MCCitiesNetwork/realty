package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.leangen.geantyref.TypeFactory;
import io.leangen.geantyref.TypeToken;
import org.bukkit.entity.Player;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * An optional region argument that steps aside for a flag. Cloud reads flags only after the last
 * argument, so without this a command such as {@code /realty set landlord GovSecurity --now}
 * would take {@code --now} for the region. When the next word starts with {@code --}, this
 * parser consumes nothing and yields an empty {@link Optional}, which the handler treats as "no
 * region given"; every other word goes to the delegate parser.
 *
 * <p>{@link #of} wraps any other optional argument the same way, such as the name in
 * {@code /realty list [name] [--page <n>]}.</p>
 *
 * <p>A value that starts with {@code --} therefore cannot be given where this parser is used.</p>
 */
public final class RegionOrFlagParser<C, T> implements ArgumentParser.FutureArgumentParser<C, Optional<T>> {

    private final ArgumentParser<C, T> delegate;

    private RegionOrFlagParser(@NotNull ArgumentParser<C, T> delegate) {
        this.delegate = delegate;
    }

    /** A WorldGuard region, or empty when a flag follows instead. */
    public static @NotNull ParserDescriptor<Source, Optional<WorldGuardRegion>> regionOrFlag() {
        return of(WorldGuardRegionResolver.worldGuardRegionResolver());
    }

    @SuppressWarnings("unchecked")
    public static <C, T> @NotNull ParserDescriptor<C, Optional<T>> of(@NotNull ParserDescriptor<C, T> delegate) {
        TypeToken<Optional<T>> valueType = (TypeToken<Optional<T>>) TypeToken.get(
                TypeFactory.parameterizedClass(Optional.class, delegate.valueType().getType()));
        return ParserDescriptor.of(new RegionOrFlagParser<>(delegate.parser()), valueType);
    }

    /** The region named in {@code ctx}, or the one {@code player} stands in, or {@code null}. Main thread only. */
    public static @Nullable WorldGuardRegion regionOrHere(@NotNull CommandContext<Source> ctx, @NotNull Player player) {
        return ctx.<Optional<WorldGuardRegion>>optional("region")
                .flatMap(Function.identity())
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
    }

    /** The parser every word that is not a flag goes to. */
    @NotNull ArgumentParser<C, T> delegate() {
        return delegate;
    }

    @Override
    public @NotNull CompletableFuture<ArgumentParseResult<Optional<T>>> parseFuture(
            @NotNull CommandContext<C> ctx,
            @NotNull CommandInput input
    ) {
        if (input.peekString().startsWith("--")) {
            return ArgumentParseResult.successFuture(Optional.empty());
        }
        return delegate.parseFuture(ctx, input).thenApply(result -> result.mapSuccess(Optional::of));
    }

    @Override
    public @NotNull SuggestionProvider<C> suggestionProvider() {
        return delegate.suggestionProvider();
    }
}
