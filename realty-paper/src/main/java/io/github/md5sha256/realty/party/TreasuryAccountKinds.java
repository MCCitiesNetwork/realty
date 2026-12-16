package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.AccountType;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/** Maps Treasury's account types to Realty's {@link AccountKind}. */
public final class TreasuryAccountKinds {

    private TreasuryAccountKinds() {}

    /** Whether an account of {@code type} is of {@code kind}; a personal account is of none. */
    public static boolean is(@NotNull AccountType type, @NotNull AccountKind kind) {
        return of(type).filter(kind::equals).isPresent();
    }

    /**
     * @return the kind; empty for a personal account, which a party names as its player, and for a
     *         type added to Treasury after this was written, which cannot be a party until it is
     *         mapped here. Without the {@code default}, such a type would throw
     *         {@link MatchException}, since this is compiled against the old enum.
     */
    public static @NotNull Optional<AccountKind> of(@NotNull AccountType type) {
        return switch (type) {
            case PERSONAL -> Optional.empty();
            case BUSINESS -> Optional.of(AccountKind.BUSINESS);
            case GOVERNMENT -> Optional.of(AccountKind.GOVERNMENT);
            case SYSTEM -> Optional.of(AccountKind.SYSTEM);
            default -> Optional.empty();
        };
    }
}
