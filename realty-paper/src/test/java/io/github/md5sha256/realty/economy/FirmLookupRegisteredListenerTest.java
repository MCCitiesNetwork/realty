package io.github.md5sha256.realty.economy;

import io.paradaux.treasury.api.BusinessAccountLookup;
import io.paradaux.treasury.api.TreasuryApi;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

class FirmLookupRegisteredListenerTest {

    private final AtomicInteger runs = new AtomicInteger();
    private final FirmLookupRegisteredListener listener = new FirmLookupRegisteredListener(runs::incrementAndGet);

    private static ServiceRegisterEvent registered(Class<?> service) {
        RegisteredServiceProvider<?> provider = mock(RegisteredServiceProvider.class);
        doReturn(service).when(provider).getService();
        ServiceRegisterEvent event = mock(ServiceRegisterEvent.class);
        doReturn(provider).when(event).getProvider();
        return event;
    }

    @Test
    void theFirmLookupRegistering_runsTheTask() {
        listener.onRegister(registered(BusinessAccountLookup.class));
        assertEquals(1, runs.get());
    }

    @Test
    void anotherServiceRegistering_doesNot() {
        listener.onRegister(registered(TreasuryApi.class));
        assertEquals(0, runs.get());
    }
}
