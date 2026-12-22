package io.github.md5sha256.realty.util;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TreasuryAccountNameServiceTest {

    @Mock
    private TreasuryApi treasury;

    private static Account account(int id, String displayName) {
        return Account.builder()
                .accountId(id)
                .displayName(displayName)
                .build();
    }

    @Test
    void name_isTheDisplayName() {
        when(treasury.getAccountById(42)).thenReturn(account(42, "GovSecurity"));
        var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, Runnable::run, Clock.systemUTC());
        assertEquals(Optional.of("GovSecurity"), service.nameOf(42).join());
    }

    @Test
    void firmName_isTheFirmsOwn_notItsAccounts() {
        FirmStaff staff = accountId -> switch (accountId) {
            case 7 -> new FirmStaff.Result.Staff(1, false, UUID.randomUUID(), Map.of(), "Acme");
            case 8 -> throw new IllegalStateException("business is down");
            default -> new FirmStaff.Result.NoFirm();
        };
        var service = new TreasuryAccountNameService(treasury, staff, Runnable::run, Clock.systemUTC());
        assertEquals(Optional.of("Acme"), service.firmNameOf(7).join());
        assertEquals(Optional.empty(), service.firmNameOf(8).join());
        assertEquals(Optional.empty(), service.firmNameOf(9).join());
    }

    @Test
    void manyFirms_takeOneTask_andOneThatFailsCostsOnlyItself() {
        FirmStaff staff = accountId -> {
            if (accountId == 8) {
                throw new IllegalStateException("business is down");
            }
            return new FirmStaff.Result.Staff(1, false, UUID.randomUUID(), Map.of(), "Acme " + accountId);
        };
        AtomicInteger tasks = new AtomicInteger();
        var service = new TreasuryAccountNameService(treasury, staff, task -> {
            tasks.incrementAndGet();
            task.run();
        }, Clock.systemUTC());
        assertEquals(Map.of(7, Optional.of("Acme 7"), 8, Optional.empty(), 9, Optional.of("Acme 9")),
                service.firmNamesOf(List.of(7, 8, 9)).join());
        assertEquals(1, tasks.get());
    }

    @Test
    void unknownAccount_isEmpty() {
        when(treasury.getAccountById(9)).thenReturn(null);
        var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, Runnable::run, Clock.systemUTC());
        assertEquals(Optional.empty(), service.nameOf(9).join());
    }

    @Test
    void withoutTreasury_isEmpty() {
        var service = new TreasuryAccountNameService(null, FirmStaff.NONE, Runnable::run, Clock.systemUTC());
        assertEquals(Optional.empty(), service.nameOf(42).join());
    }

    @Test
    void treasuryThrows_isEmpty_notExceptional() {
        when(treasury.getAccountById(42)).thenThrow(new IllegalStateException("database is down"));
        var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, Runnable::run, Clock.systemUTC());
        var future = service.nameOf(42);
        assertEquals(Optional.empty(), future.join());
        assertEquals(false, future.isCompletedExceptionally());
    }

    @Test
    void namesOf_keepsTheOrderAsked() {
        when(treasury.getAccountById(2)).thenReturn(account(2, "Acme"));
        when(treasury.getAccountById(1)).thenReturn(null);
        var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, Runnable::run, Clock.systemUTC());
        Map<Integer, Optional<String>> names = service.namesOf(List.of(2, 1)).join();
        assertEquals(List.of(2, 1), List.copyOf(names.keySet()));
        assertEquals(Optional.of("Acme"), names.get(2));
        assertEquals(Optional.empty(), names.get(1));
    }

    @Test
    void aName_isReadOnceWhileItIsKept_andAFailureIsNotKept() {
        when(treasury.getAccountById(42)).thenThrow(new IllegalStateException("down"))
                .thenReturn(account(42, "Interior"));
        Instant start = Instant.EPOCH;
        Clock clock = Mockito.mock(Clock.class);
        when(clock.instant()).thenReturn(start);
        var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, Runnable::run, clock);

        assertEquals(Optional.empty(), service.nameOf(42).join());
        for (int i = 0; i < 3; i++) {
            assertEquals(Optional.of("Interior"), service.nameOf(42).join());
        }
        verify(treasury, times(2)).getAccountById(42);

        when(clock.instant()).thenReturn(start.plus(TreasuryAccountNameService.TTL));
        service.nameOf(42).join();
        verify(treasury, times(3)).getAccountById(42);
    }

    /** Anyone can ask the REST API for names, so what it asks must not pile up in the game server. */
    @Test
    void moreRequestsThanTheExecutorTakes_getNoNamesAtOnce() throws InterruptedException {
        CountDownLatch treasuryAnswers = new CountDownLatch(1);
        when(treasury.getAccountById(anyInt())).thenAnswer(call -> {
            treasuryAnswers.await();
            return account(call.getArgument(0), "Interior");
        });
        ExecutorService executor = TreasuryAccountNameService.newExecutor(Thread::new);
        try {
            var service = new TreasuryAccountNameService(treasury, FirmStaff.NONE, executor, Clock.systemUTC());
            int taken = TreasuryAccountNameService.THREADS + TreasuryAccountNameService.WAITING;
            List<CompletableFuture<Optional<String>>> waiting = IntStream.range(0, taken).mapToObj(service::nameOf).toList();

            CompletableFuture<Optional<String>> refused = service.nameOf(taken);

            assertEquals(Optional.empty(), refused.getNow(null));
            assertEquals(false, waiting.stream().anyMatch(CompletableFuture::isDone));
            treasuryAnswers.countDown();
            waiting.forEach(name -> assertEquals(Optional.of("Interior"), name.join()));
        } finally {
            treasuryAnswers.countDown();
            executor.shutdownNow();
        }
    }
}
