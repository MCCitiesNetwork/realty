package io.github.md5sha256.realty.util;

import io.github.md5sha256.realty.api.AccountNameService;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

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
        if (this.treasury == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return read(() -> lookUp(this.treasury, accountId));
    }

    @Override
    public @NotNull CompletableFuture<Optional<String>> firmNameOf(int accountId) {
        return read(() -> this.firmStaff.forAccount(accountId) instanceof FirmStaff.Result.Staff firm
                ? Optional.of(firm.name()) : Optional.empty());
    }

    private @NotNull CompletableFuture<Optional<String>> read(@NotNull Supplier<Optional<String>> lookup) {
        try {
            return CompletableFuture.supplyAsync(lookup, this.dbExecutor)
                    .exceptionally(ex -> Optional.empty());
        } catch (RuntimeException ex) {
            // The executor refused the task, for instance while shutting down.
            return CompletableFuture.completedFuture(Optional.empty());
        }
    }

    private static @NotNull Optional<String> lookUp(@NotNull TreasuryApi treasury, int accountId) {
        Account account = treasury.getAccountById(accountId);
        return account == null ? Optional.empty() : Optional.ofNullable(account.getDisplayName());
    }
}
