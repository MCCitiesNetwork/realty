package io.github.md5sha256.realty.listener;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.TitleHeldRegionTag;
import io.github.md5sha256.realty.database.mapper.FreeholdContractMapper;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.settings.ExemptAccountTypes;
import io.github.md5sha256.realty.settings.TagMatch;
import io.github.md5sha256.realty.settings.TaxRule;
import io.github.md5sha256.realty.settings.TaxSettings;
import io.paradaux.treasury.api.TaxApi;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.event.TaxCycleEvent;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import io.paradaux.treasury.model.tax.TaxCollection;
import io.paradaux.treasury.model.tax.TaxCycleType;
import io.paradaux.treasury.utils.Idempotency;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Who pays property tax, from which account, and who does not. The one rule charges $1 a plot. */
class PropertyTaxListenerTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID STEVE = UUID.randomUUID();
    private static final Instant PERIOD = Instant.ofEpochMilli(1000);
    private static final int TOWN_HALL = 1;
    private static final Party ACME = Party.account(5, AccountKind.BUSINESS);
    private static final Party POLICE = Party.account(7, AccountKind.GOVERNMENT);

    private final TreasuryApi treasury = Mockito.mock(TreasuryApi.class);
    private final TaxApi taxApi = Mockito.mock(TaxApi.class);
    private final List<TitleHeldRegionTag> rows = new ArrayList<>();
    private final List<TaxCollection> collected = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private Supplier<CompletableFuture<Void>> closedFirms = () -> CompletableFuture.completedFuture(null);

    @BeforeEach
    void setUp() {
        account(TOWN_HALL, AccountType.GOVERNMENT, false, false);
        account(5, AccountType.BUSINESS, false, false);
        account(7, AccountType.GOVERNMENT, false, false);
        Account townHall = treasury.getAccountById(TOWN_HALL);
        Mockito.when(treasury.getGovernmentAccountByName("TownHall")).thenReturn(townHall);
        Mockito.when(treasury.getAccountsByOwner(STEVE)).thenReturn(List.of(
                Account.builder().accountId(100).accountType(AccountType.PERSONAL).build()));
        Mockito.when(taxApi.collectBatch(ArgumentMatchers.any())).thenAnswer(call -> {
            collected.addAll(call.getArgument(0));
            return List.of();
        });
    }

    private void account(int id, AccountType type, boolean archived, boolean needsAuthorization) {
        Account account = Account.builder().accountId(id).accountType(type).isArchived(archived)
                .requiresAuthorization(needsAuthorization).build();
        Mockito.when(treasury.getAccountById(id)).thenReturn(account);
    }

    private void holds(Party titleHolder, int plots) {
        for (int i = 0; i < plots; i++) {
            rows.add(new TitleHeldRegionTag(1, titleHolder, WORLD_ID, "plot" + rows.size(), null));
        }
    }

    private static TaxSettings settings(ExemptAccountTypes exemptTypes, List<UUID> exemptUuids,
                                        List<String> exemptParties) {
        return new TaxSettings(true, "TownHall", exemptUuids, exemptTypes, exemptParties,
                List.of(new TaxRule(new TagMatch(List.of(), List.of()), "<plots>", 0)));
    }

    private void run(TaxSettings settings) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() > Level.INFO.intValue()) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Database database = Mockito.mock(Database.class);
        SqlSessionWrapper session = Mockito.mock(SqlSessionWrapper.class);
        FreeholdContractMapper freeholds = Mockito.mock(FreeholdContractMapper.class);
        Mockito.when(database.openSession(true)).thenReturn(session);
        Mockito.when(session.freeholdContractMapper()).thenReturn(freeholds);
        Mockito.when(freeholds.selectTitleHeldRegionTags()).thenAnswer(call -> List.copyOf(rows));
        new PropertyTaxListener(database, treasury, new AtomicReference<>(settings),
                () -> closedFirms.get(), Duration.ofMillis(50), PropertyTaxListenerTest::find, logger)
                .onTaxCycle(new TaxCycleEvent(TaxCycleType.DAILY, PERIOD, taxApi));
    }

    private static PartyResolver.Resolution find(PartyName name) {
        return switch (name.typed()) {
            case "bus:Acme" -> PartyResolver.Resolution.Resolved.account(5, AccountKind.BUSINESS);
            case "Steve" -> PartyResolver.Resolution.Resolved.player(STEVE, "Steve");
            default -> new PartyRefusal(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name.typed());
        };
    }

    private void run() {
        run(settings(null, List.of(), List.of()));
    }

    /** The tax each account paid, in dollars. */
    private Map<Integer, Integer> charged() {
        Map<Integer, Integer> charged = new TreeMap<>();
        collected.forEach(tax -> charged.put(tax.sourceAccountId(), tax.amount().intValueExact()));
        return charged;
    }

    @Test
    void aPlayerAndAFirm_eachPayFromTheirOwnAccount() {
        holds(Party.personal(STEVE), 2);
        holds(ACME, 3);

        run();

        Assertions.assertEquals(Map.of(100, 2, 5, 3), charged());
        Assertions.assertTrue(collected.stream().allMatch(tax -> tax.destinationAccountId() == TOWN_HALL));
        Assertions.assertTrue(collected.stream().anyMatch(tax -> Arrays.equals(tax.dedupKey(),
                Idempotency.sha256("realty:property_tax:account:5:1000"))));
    }

    @Test
    void aGroupAndItsAccount_areCountedTogether() {
        holds(ACME, 1);
        holds(Party.group("builders", 5, AccountKind.BUSINESS), 2);

        run();

        Assertions.assertEquals(Map.of(5, 3), charged());
    }

    @Test
    void governmentsAndSystemAccounts_areExempt_unlessTheFileSaysOtherwise() {
        holds(POLICE, 1);
        holds(Party.group("police", 7, AccountKind.GOVERNMENT), 1);
        holds(Party.account(9, AccountKind.SYSTEM), 1);
        holds(ACME, 1);

        run();
        Assertions.assertEquals(Map.of(5, 1), charged());

        collected.clear();
        run(settings(new ExemptAccountTypes(true, false, true), List.of(), List.of()));
        Assertions.assertEquals(Map.of(7, 2), charged());
    }

    @Test
    void namedParties_areExempt() {
        holds(ACME, 1);
        holds(Party.personal(STEVE), 1);

        run(settings(null, List.of(), List.of("bus:Acme", "Steve")));
        Assertions.assertEquals(Map.of(), charged());

        run(settings(null, List.of(STEVE), List.of()));
        Assertions.assertEquals(Map.of(5, 1), charged());
    }

    @Test
    void anExemptPartyThatCannotBeFound_isLogged_andEveryoneElseIsTaxed() {
        holds(ACME, 1);

        run(settings(null, List.of(), List.of("bus:Acmee")));

        Assertions.assertEquals(Map.of(5, 1), charged());
        Assertions.assertEquals(1, warnings.size());
        Assertions.assertTrue(warnings.getFirst().contains("exempt-parties") && warnings.getFirst().contains("Acmee"),
                warnings.toString());
    }

    @Test
    void theAccountThatReceivesTheTax_isNeverCharged() {
        holds(Party.account(TOWN_HALL, AccountKind.GOVERNMENT), 2);
        holds(ACME, 1);

        run(settings(new ExemptAccountTypes(false, false, false), List.of(), List.of()));

        Assertions.assertEquals(Map.of(5, 1), charged());
    }

    @Test
    void treasurysDefaultAccount_isNotChargedWhenItReceivesTheTax() {
        Mockito.when(treasury.getGovernmentAccountByName("TownHall")).thenReturn(null);
        Mockito.when(taxApi.getDefaultTaxAccountId()).thenReturn(7);
        holds(POLICE, 2);

        run(settings(new ExemptAccountTypes(false, false, false), List.of(), List.of()));

        Assertions.assertEquals(Map.of(), charged());
    }

    @Test
    void anAccountThatCannotPay_isSkippedWithAWarning() {
        account(5, AccountType.BUSINESS, true, false);
        account(6, AccountType.BUSINESS, false, true);
        holds(ACME, 1);
        holds(Party.account(6, AccountKind.BUSINESS), 1);
        holds(Party.account(8, AccountKind.BUSINESS), 1);
        holds(Party.personal(STEVE), 1);

        run();

        Assertions.assertEquals(Map.of(100, 1), charged());
        Assertions.assertEquals(3, warnings.size(), warnings.toString());
    }

    @Test
    void aPlayerWithNoAccountOfTheirOwn_isNotChargedFromTheirFirm() {
        Account acme = treasury.getAccountById(5);
        Mockito.when(treasury.getAccountsByOwner(STEVE)).thenReturn(List.of(acme));
        holds(Party.personal(STEVE), 1);

        run();

        Assertions.assertEquals(Map.of(), charged());
        Assertions.assertEquals(1, warnings.size(), warnings.toString());
    }

    @Test
    void closedFirms_passTheirPlotsOnBeforeTheyAreCounted() {
        holds(ACME, 2);
        closedFirms = () -> {
            rows.clear();
            holds(Party.personal(STEVE), 2);
            return CompletableFuture.completedFuture(null);
        };

        run();

        Assertions.assertEquals(Map.of(100, 2), charged());
    }

    @Test
    void closedFirmsThatTakeTooLongOrFail_doNotStopTheTax() {
        holds(Party.personal(STEVE), 1);

        closedFirms = CompletableFuture::new;
        run();
        closedFirms = () -> CompletableFuture.failedFuture(new IllegalStateException("down"));
        run();

        Assertions.assertEquals(2, collected.size());
        Assertions.assertEquals(2, warnings.size());
    }
}
