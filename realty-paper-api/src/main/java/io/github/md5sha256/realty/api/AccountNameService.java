package io.github.md5sha256.realty.api;

import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;

/**
 * Resolves the display names of Treasury accounts, for callers that cannot reach Treasury
 * themselves, such as the query-service module.
 *
 * <p>The name is the account's bare display name, without a kind suffix. Every method is safe to
 * call from any thread and never completes exceptionally: an account that cannot be resolved,
 * including every account on a server without Treasury, completes with {@link Optional#empty()}.</p>
 */
public interface AccountNameService {

    @NotNull CompletableFuture<Optional<String>> nameOf(int accountId);

    /**
     * The name of the firm an account belongs to, which is what a player types after {@code bus:}.
     * The account has a name of its own, such as {@code Acme Corporate Account}. Empty when the
     * account is no firm's, and without the Business plugin.
     */
    default @NotNull CompletableFuture<Optional<String>> firmNameOf(int accountId) {
        return CompletableFuture.completedFuture(Optional.empty());
    }

    /**
     * Resolves many accounts at once. The returned map contains every requested id, in request
     * order, so a caller can distinguish "no name" from "not asked".
     */
    default @NotNull CompletableFuture<Map<Integer, Optional<String>>> namesOf(
            @NotNull Collection<Integer> accountIds) {
        return all(accountIds, this::nameOf);
    }

    /** As {@link #namesOf}, with the name from {@link #firmNameOf}. */
    default @NotNull CompletableFuture<Map<Integer, Optional<String>>> firmNamesOf(
            @NotNull Collection<Integer> accountIds) {
        return all(accountIds, this::firmNameOf);
    }

    private static @NotNull CompletableFuture<Map<Integer, Optional<String>>> all(
            @NotNull Collection<Integer> accountIds,
            @NotNull IntFunction<CompletableFuture<Optional<String>>> lookup) {
        Map<Integer, CompletableFuture<Optional<String>>> pending = new LinkedHashMap<>();
        for (int accountId : accountIds) {
            pending.computeIfAbsent(accountId, lookup::apply);
        }
        return CompletableFuture.allOf(pending.values().toArray(CompletableFuture[]::new))
                .thenApply(ignored -> {
                    Map<Integer, Optional<String>> resolved = new LinkedHashMap<>();
                    pending.forEach((id, future) -> resolved.put(id, future.join()));
                    return resolved;
                });
    }
}
