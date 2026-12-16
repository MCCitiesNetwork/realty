package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.AccountType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Optional;

class TreasuryAccountKindsTest {

    @Test
    void eachNamedAccountTypeHasItsKind() {
        Assertions.assertEquals(Optional.of(AccountKind.BUSINESS), TreasuryAccountKinds.of(AccountType.BUSINESS));
        Assertions.assertEquals(Optional.of(AccountKind.GOVERNMENT), TreasuryAccountKinds.of(AccountType.GOVERNMENT));
        Assertions.assertEquals(Optional.of(AccountKind.SYSTEM), TreasuryAccountKinds.of(AccountType.SYSTEM));
    }

    @Test
    void aPersonalAccountHasNoKind() {
        Assertions.assertEquals(Optional.empty(), TreasuryAccountKinds.of(AccountType.PERSONAL));
    }
}
