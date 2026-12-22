package io.github.md5sha256.realty.util;

import io.github.md5sha256.realty.api.AccountNameService;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

/**
 * {@link AccountNameService} over Treasury, and the Business plugin for firms.
 *
 * <p>Looking up an account is a blocking database read, so it never runs on the caller's thread.
 * Anyone who can reach the REST API can cause one, so it does not run on the database executor
 * either, which players' commands share, but on one that takes only so much work: see
 * {@link #newExecutor}. A name that was read is kept for {@link #TTL}; one that could not be read is
 * empty and is not kept. Without Treasury every name is empty. Unlike {@link PartyNames}, this adds
 * no kind suffix: its callers ask for the bare name.</p>
 */
public final class TreasuryAccountNameService implements AccountNameService {

    static final Duration TTL = Duration.ofSeconds(60);
    static final int THREADS = 2;
    static final int WAITING = 32;

    private final @Nullable TreasuryApi treasury;
    private final FirmStaff firmStaff;
    private final Executor executor;
    private final ExpiringCache<Integer, Optional<String>> accountNames;
    private final ExpiringCache<Integer, Optional<String>> firmNames;

    public TreasuryAccountNameService(@Nullable TreasuryApi treasury, @NotNull FirmStaff firmStaff,
                                      @NotNull Executor executor, @NotNull Clock clock) {
        this.treasury = treasury;
        this.firmStaff = firmStaff;
        this.executor = Objects.requireNonNull(executor, "executor");
        this.accountNames = new ExpiringCache<>(clock, TTL);
        this.firmNames = new ExpiringCache<>(clock, TTL);
    }

    /**
     * An executor for this service alone, of {@link #THREADS} threads that end when idle. It refuses a
     * request when {@link #WAITING} others wait already, and that request then gets no names.
     */
    public static @NotNull ExecutorService newExecutor(@NotNull ThreadFactory threadFactory) {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(THREADS, THREADS, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(WAITING), threadFactory);
        executor.allowCoreThreadTimeOut(true);
        return executor;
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
                : read(accountIds, id -> this.accountNames.get(id,
                        missing -> lookUp(this.treasury, missing)));
    }

    @Override
    public @NotNull CompletableFuture<Map<Integer, Optional<String>>> firmNamesOf(
            @NotNull Collection<Integer> accountIds) {
        return read(accountIds, id -> this.firmNames.get(id, this.firmStaff::name));
    }

    private static @NotNull CompletableFuture<Optional<String>> one(
            int accountId, @NotNull CompletableFuture<Map<Integer, Optional<String>>> names) {
        return names.thenApply(found -> found.get(accountId));
    }

    /** One task for the whole request, so that a long one cannot take every thread. */
    private @NotNull CompletableFuture<Map<Integer, Optional<String>>> read(
            @NotNull Collection<Integer> accountIds, @NotNull IntFunction<Optional<String>> lookup) {
        List<Integer> asked = List.copyOf(accountIds);
        try {
            return CompletableFuture.supplyAsync(() -> {
                Map<Integer, Optional<String>> names = unnamed(asked);
                names.replaceAll((id, unnamed) -> nameOrEmpty(id, lookup));
                return names;
            }, this.executor);
        } catch (RuntimeException ex) {
            // The executor refused the task: it has enough waiting, or is shutting down.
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
