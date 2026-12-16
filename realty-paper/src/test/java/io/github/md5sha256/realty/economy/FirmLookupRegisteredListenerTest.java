package io.github.md5sha256.realty.economy;

import io.paradaux.treasury.api.BusinessAccountLookup;
import io.paradaux.treasury.api.TreasuryApi;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import org.mockito.Mockito;

class FirmLookupRegisteredListenerTest {

    private final AtomicInteger runs = new AtomicInteger();
    private final FirmLookupRegisteredListener listener = new FirmLookupRegisteredListener(runs::incrementAndGet);

    private static ServiceRegisterEvent registered(Class<?> service) {
        RegisteredServiceProvider<?> provider = Mockito.mock(RegisteredServiceProvider.class);
        Mockito.doReturn(service).when(provider).getService();
        ServiceRegisterEvent event = Mockito.mock(ServiceRegisterEvent.class);
        Mockito.doReturn(provider).when(event).getProvider();
        return event;
    }

    @Test
    void theFirmLookupRegistering_runsTheTask() {
        listener.onRegister(registered(BusinessAccountLookup.class));
        Assertions.assertEquals(1, runs.get());
    }

    @Test
    void anotherServiceRegistering_doesNot() {
        listener.onRegister(registered(TreasuryApi.class));
        Assertions.assertEquals(0, runs.get());
    }
}
