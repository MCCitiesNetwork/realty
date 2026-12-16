package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.AccountType;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/** Maps Treasury's account types to Realty's {@link AccountKind}. */
public final class TreasuryAccountKinds {

    private TreasuryAccountKinds() {}

    /** @return the kind; empty for a personal account, which a party names as its player */
    /** Whether an account of {@code type} is of {@code kind}; a personal account is of none. */
    public static boolean is(@NotNull AccountType type, @NotNull AccountKind kind) {
        return of(type).filter(kind::equals).isPresent();
    }

    public static @NotNull Optional<AccountKind> of(@NotNull AccountType type) {
        return switch (type) {
            case PERSONAL -> Optional.empty();
            case BUSINESS -> Optional.of(AccountKind.BUSINESS);
            case GOVERNMENT -> Optional.of(AccountKind.GOVERNMENT);
            case SYSTEM -> Optional.of(AccountKind.SYSTEM);
        };
    }
}
