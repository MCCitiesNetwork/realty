package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.AccountType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Maps Treasury's account types to Realty's {@link AccountKind}. */
public final class TreasuryAccountKinds {

    private TreasuryAccountKinds() {}

    /** @return the kind, or {@code null} for a personal account, which a party names as its player */
    public static @Nullable AccountKind of(@NotNull AccountType type) {
        return switch (type) {
            case PERSONAL -> null;
            case BUSINESS -> AccountKind.BUSINESS;
            case GOVERNMENT -> AccountKind.GOVERNMENT;
            case SYSTEM -> AccountKind.SYSTEM;
        };
    }
}
