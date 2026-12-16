package io.github.md5sha256.realty.listener;

import org.bukkit.event.server.ServerLoadEvent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

class ServerLoadedListenerTest {

    @ParameterizedTest
    @EnumSource(ServerLoadEvent.LoadType.class)
    void everyLoad_runsTheTaskOnce(ServerLoadEvent.LoadType type) {
        // On /reload too, plugins enable again in order, so Business registers its lookup after Realty.
        AtomicInteger runs = new AtomicInteger();
        ServerLoadEvent event = mock(ServerLoadEvent.class);
        lenient().when(event.getType()).thenReturn(type);
        new ServerLoadedListener(runs::incrementAndGet).onServerLoad(event);
        assertEquals(1, runs.get());
    }
}
