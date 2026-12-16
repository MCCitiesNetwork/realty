package io.github.md5sha256.realty.economy;

import io.paradaux.treasury.api.BusinessAccountLookup;
import org.bukkit.Server;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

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
        when(server.getServicesManager()).thenReturn(services);
        firms = new BusinessFirmLookup(server);
    }

    @Test
    void withoutBusiness_isUnavailableAndFindsNothing() {
        assertFalse(firms.isAvailable());
        assertNull(firms.defaultAccountId("Acme"));
    }

    @Test
    void withBusiness_asksItsLookup() {
        when(services.load(BusinessAccountLookup.class)).thenReturn(lookup);
        when(lookup.findDefaultAccount("Acme")).thenReturn(7);

        assertTrue(firms.isAvailable());
        assertEquals(7, firms.defaultAccountId("Acme"));
    }

    @Test
    void businessThatEnablesLater_isFoundThen() {
        assertFalse(firms.isAvailable());
        when(services.load(BusinessAccountLookup.class)).thenReturn(lookup);

        assertTrue(firms.isAvailable());
    }
}
