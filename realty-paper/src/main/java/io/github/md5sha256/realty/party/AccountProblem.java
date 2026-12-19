package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.Account;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * Why a Treasury account cannot be named as a party of a kind, or pay or be paid as one. The one
 * rule that resolving a name, offering it as a suggestion and paying from it all apply.
 */
public enum AccountProblem {
    /** The account is not of the kind it was named or stored as. */
    WRONG_KIND,
    /** Treasury keeps the account but no longer lets it pay or be paid. */
    ARCHIVED,
    /** A payment from the account needs an authorizer, which Realty never is. */
    REQUIRES_AUTHORIZATION;

    /** @return the first problem, checked in the order the constants are declared; empty if none */
    public static @NotNull Optional<AccountProblem> of(@NotNull Account account, @NotNull AccountKind kind) {
        if (!TreasuryAccountKinds.is(account.getAccountType(), kind)) {
            return Optional.of(WRONG_KIND);
        }
        if (account.isArchived()) {
            return Optional.of(ARCHIVED);
        }
        if (account.isRequiresAuthorization()) {
            return Optional.of(REQUIRES_AUTHORIZATION);
        }
        return Optional.empty();
    }
}
