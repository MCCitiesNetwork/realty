package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.command.util.FirmLookup;
import io.paradaux.treasury.api.BusinessAccountLookup;
import org.bukkit.Server;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.logging.Logger;

@ExtendWith(MockitoExtension.class)
class BusinessFirmLookupTest {

    @Mock
    private Server server;

    @Mock
    private ServicesManager services;

    @Mock
    private BusinessAccountLookup lookup;

    private BusinessFirmLookup firms;

    @BeforeEach
    void setUp() {
        Mockito.lenient().when(server.getServicesManager()).thenReturn(services);
        firms = new BusinessFirmLookup(server);
    }

    @Test
    void withoutBusiness_hasNoFirms() {
        Assertions.assertEquals(Optional.empty(), firms.current());
    }

    @Test
    void withBusiness_asksItsLookup() {
        Mockito.when(services.load(BusinessAccountLookup.class)).thenReturn(lookup);
        Mockito.when(lookup.findDefaultAccount("Acme")).thenReturn(7);
        Mockito.when(lookup.findDefaultAccount("Nobody")).thenReturn(null);

        FirmLookup.Firms current = firms.current().orElseThrow();
        Assertions.assertEquals(OptionalInt.of(7), current.defaultAccountId("Acme"));
        Assertions.assertEquals(OptionalInt.empty(), current.defaultAccountId("Nobody"));
    }

    @Test
    void businessThatEnablesLater_isFoundThen() {
        Assertions.assertEquals(Optional.empty(), firms.current());
        Mockito.when(services.load(BusinessAccountLookup.class)).thenReturn(lookup);

        Assertions.assertTrue(firms.current().isPresent());
    }

    @Test
    void aTreasuryWithTheLookup_supportsFirms() {
        Assertions.assertTrue(BusinessFirmLookup.isSupported(Logger.getAnonymousLogger()));
    }
}
