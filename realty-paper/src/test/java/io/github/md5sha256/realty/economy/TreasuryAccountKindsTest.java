package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.api.AccountKind;
import io.paradaux.treasury.model.economy.AccountType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TreasuryAccountKindsTest {

    @Test
    void eachNamedAccountTypeHasItsKind() {
        assertEquals(AccountKind.BUSINESS, TreasuryAccountKinds.of(AccountType.BUSINESS));
        assertEquals(AccountKind.GOVERNMENT, TreasuryAccountKinds.of(AccountType.GOVERNMENT));
        assertEquals(AccountKind.SYSTEM, TreasuryAccountKinds.of(AccountType.SYSTEM));
    }

    @Test
    void aPersonalAccountHasNoKind() {
        assertNull(TreasuryAccountKinds.of(AccountType.PERSONAL));
    }
}
