package io.github.md5sha256.realty.util;

import io.github.md5sha256.realty.api.AccountNameService;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.IntFunction;

/**
 * {@link AccountNameService} over Treasury, and the Business plugin for firms.
 *
 * <p>Looking up an account is a blocking database read, so it runs on the database executor and
 * never on the caller's thread. Without Treasury every name is empty. Unlike {@link PartyNames},
 * this keeps no cache and adds no kind suffix: its callers ask for the bare name.</p>
 */
public final class TreasuryAccountNameService implements AccountNameService {

    private final @Nullable TreasuryApi treasury;
    private final FirmStaff firmStaff;
    private final Executor dbExecutor;

    public TreasuryAccountNameService(@Nullable TreasuryApi treasury, @NotNull FirmStaff firmStaff,
                                      @NotNull Executor dbExecutor) {
        this.treasury = treasury;
        this.firmStaff = firmStaff;
        this.dbExecutor = Objects.requireNonNull(dbExecutor, "dbExecutor");
    }

    @Override
    public @NotNull CompletableFuture<Optional<String>> nameOf(int accountId) {
        return one(accountId, namesOf(List.of(accountId)));
    }

    @Override
    public @NotNull CompletableFuture<Optional<String>> firmNameOf(int accountId) {
        return one(accountId, firmNamesOf(List.of(accountId)));
    }

    @Override
    public @NotNull CompletableFuture<Map<Integer, Optional<String>>> namesOf(@NotNull Collection<Integer> accountIds) {
        return this.treasury == null ? CompletableFuture.completedFuture(unnamed(accountIds))
                : read(accountIds, id -> lookUp(this.treasury, id));
    }

    @Override
    public @NotNull CompletableFuture<Map<Integer, Optional<String>>> firmNamesOf(
            @NotNull Collection<Integer> accountIds) {
        return read(accountIds, this.firmStaff::name);
    }

    private static @NotNull CompletableFuture<Optional<String>> one(
            int accountId, @NotNull CompletableFuture<Map<Integer, Optional<String>>> names) {
        return names.thenApply(found -> found.get(accountId));
    }

    /** One task for the whole request, so that a long one cannot take every database thread. */
    private @NotNull CompletableFuture<Map<Integer, Optional<String>>> read(
            @NotNull Collection<Integer> accountIds, @NotNull IntFunction<Optional<String>> lookup) {
        List<Integer> asked = List.copyOf(accountIds);
        try {
            return CompletableFuture.supplyAsync(() -> {
                Map<Integer, Optional<String>> names = unnamed(asked);
                names.replaceAll((id, unnamed) -> nameOrEmpty(id, lookup));
                return names;
            }, this.dbExecutor);
        } catch (RuntimeException ex) {
            // The executor refused the task, for instance while shutting down.
            return CompletableFuture.completedFuture(unnamed(asked));
        }
    }

    /** One account that cannot be read does not cost the others their names. */
    private static @NotNull Optional<String> nameOrEmpty(int accountId, @NotNull IntFunction<Optional<String>> lookup) {
        try {
            return lookup.apply(accountId);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private static @NotNull Map<Integer, Optional<String>> unnamed(@NotNull Collection<Integer> accountIds) {
        Map<Integer, Optional<String>> names = new LinkedHashMap<>();
        accountIds.forEach(id -> names.put(id, Optional.empty()));
        return names;
    }

    private static @NotNull Optional<String> lookUp(@NotNull TreasuryApi treasury, int accountId) {
        Account account = treasury.getAccountById(accountId);
        return account == null ? Optional.empty() : Optional.ofNullable(account.getDisplayName());
    }
}
