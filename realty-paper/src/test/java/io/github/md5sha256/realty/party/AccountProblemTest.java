package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.paradaux.treasury.model.economy.AccountType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Optional;

class AccountProblemTest {

    @Test
    void anAccountOfTheKindThatCanPay_hasNoProblem() {
        Assertions.assertEquals(Optional.empty(),
                AccountProblem.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Interior"), AccountKind.GOVERNMENT));
    }

    @Test
    void eachProblem_isFound() {
        Assertions.assertEquals(Optional.of(AccountProblem.WRONG_KIND),
                AccountProblem.of(TestAccounts.account(1, AccountType.BUSINESS, "Acme"), AccountKind.GOVERNMENT));
        Assertions.assertEquals(Optional.of(AccountProblem.WRONG_KIND),
                AccountProblem.of(TestAccounts.account(1, AccountType.PERSONAL, "Steve"), AccountKind.GOVERNMENT));
        Assertions.assertEquals(Optional.of(AccountProblem.ARCHIVED),
                AccountProblem.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Old").withArchived(true),
                        AccountKind.GOVERNMENT));
        Assertions.assertEquals(Optional.of(AccountProblem.REQUIRES_AUTHORIZATION),
                AccountProblem.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Vault")
                        .withRequiresAuthorization(true), AccountKind.GOVERNMENT));
    }

    /** The kind is checked first: an archived account of another kind is named as the wrong kind. */
    @Test
    void theKindIsCheckedFirst_thenArchived_thenAuthorization() {
        Assertions.assertEquals(Optional.of(AccountProblem.WRONG_KIND),
                AccountProblem.of(TestAccounts.account(1, AccountType.BUSINESS, "Acme").withArchived(true)
                        .withRequiresAuthorization(true), AccountKind.GOVERNMENT));
        Assertions.assertEquals(Optional.of(AccountProblem.ARCHIVED),
                AccountProblem.of(TestAccounts.account(1, AccountType.GOVERNMENT, "Old").withArchived(true)
                        .withRequiresAuthorization(true), AccountKind.GOVERNMENT));
    }
}
