package io.github.md5sha256.realty.economy;

import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Treasury accounts for tests. */
public final class TestAccounts {

    private TestAccounts() {}

    public static @NotNull Account account(int id, @NotNull AccountType type, @Nullable String displayName) {
        return Account.builder()
                .accountId(id)
                .accountType(type)
                .displayName(displayName)
                .build();
    }
}
