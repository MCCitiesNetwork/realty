package io.github.md5sha256.realty.tax;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.tax.TaxPayers.Payer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

class TaxPayersTest {

    @Test
    void aPlayersKey_isTheOneAlreadyInTreasury() {
        UUID id = UUID.fromString("3a1c88f0-0000-0000-0000-0000000000a1");
        Assertions.assertEquals("realty:property_tax:3a1c88f0-0000-0000-0000-0000000000a1:1000",
                TaxPayers.dedupKey(new Payer.Player(id), 1000));
        Assertions.assertEquals("realty:property_tax:account:5:1000",
                TaxPayers.dedupKey(new Payer.Account(5, AccountKind.BUSINESS), 1000));
    }

    @Test
    void aGroup_paysFromTheAccountItIsMappedTo() {
        Assertions.assertEquals(TaxPayers.of(Party.account(7, AccountKind.GOVERNMENT)),
                TaxPayers.of(Party.group("police", 7, AccountKind.GOVERNMENT)));
    }
}
