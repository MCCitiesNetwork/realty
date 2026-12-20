package io.github.md5sha256.realty.listener;

import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.TitleHeldRegionTag;
import io.github.md5sha256.realty.party.AccountProblem;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.settings.TaxSettings;
import io.github.md5sha256.realty.tax.PropertyTaxPolicy;
import io.github.md5sha256.realty.tax.TaxPayers;
import io.github.md5sha256.realty.tax.TaxPayers.Payer;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.event.TaxCycleEvent;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import io.paradaux.treasury.model.tax.TaxCollection;
import io.paradaux.treasury.model.tax.TaxCycleType;
import io.paradaux.treasury.model.tax.TaxResult;
import io.paradaux.treasury.utils.Idempotency;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class PropertyTaxListener implements Listener {

    private static final UUID SYSTEM_UUID = new UUID(0L, 0L);
    private static final String PLUGIN_SYSTEM = "realty";
    private static final String TAX_TYPE = "property_tax";

    private final Database database;
    private final TreasuryApi treasuryApi;
    private final AtomicReference<TaxSettings> taxSettings;
    private final Supplier<CompletableFuture<Void>> closedFirms;
    private final Duration closedFirmsWait;
    private final Function<PartyName, PartyResolver.Resolution> parties;
    private final Logger logger;

    /**
     * @param closedFirms     passes on the plots of closed firms, so that the plots' new owners are charged
     * @param closedFirmsWait how long to wait for that before charging anyway
     * @param parties         finds a party in {@code exempt-parties}; may block
     */
    public PropertyTaxListener(
            @NotNull Database database,
            @NotNull TreasuryApi treasuryApi,
            @NotNull AtomicReference<TaxSettings> taxSettings,
            @NotNull Supplier<CompletableFuture<Void>> closedFirms,
            @NotNull Duration closedFirmsWait,
            @NotNull Function<PartyName, PartyResolver.Resolution> parties,
            @NotNull Logger logger
    ) {
        this.database = database;
        this.treasuryApi = treasuryApi;
        this.taxSettings = taxSettings;
        this.closedFirms = closedFirms;
        this.closedFirmsWait = closedFirmsWait;
        this.parties = parties;
        this.logger = logger;
    }

    @EventHandler
    public void onTaxCycle(@NotNull TaxCycleEvent event) {
        if (event.getCycleType() != TaxCycleType.DAILY) {
            return;
        }
        TaxSettings settings = taxSettings.get();
        if (!settings.enabled()) {
            return;
        }

        if (!passOnClosedFirms()) {
            return;
        }

        // Compile the tag-matched formula ruleset for this cycle.
        PropertyTaxPolicy policy = PropertyTaxPolicy.compile(settings, logger);

        // Enumerate every title-held region with its tags, then fold into
        // payer -> (region -> tag set).
        Map<Payer, Map<String, Set<String>>> regionsByPayer = new HashMap<>();
        try (SqlSessionWrapper session = database.openSession(true)) {
            for (TitleHeldRegionTag row : session.freeholdContractMapper().selectTitleHeldRegionTags()) {
                Map<String, Set<String>> regions =
                        regionsByPayer.computeIfAbsent(TaxPayers.of(row.titleHolder()), k -> new HashMap<>());
                Set<String> tags = regions.computeIfAbsent(row.worldGuardRegionId(), k -> new HashSet<>());
                if (row.tagId() != null) {
                    tags.add(row.tagId());
                }
            }
        } catch (Exception e) {
            logger.severe("Failed to load title-held regions for property tax collection: " + e.getMessage());
            return;
        }

        Set<Payer> exempt = exemptPayers(settings);
        Instant periodStart = event.getPeriodStart();

        // Resolve the configured destination account once for the whole batch.
        Integer destinationAccountId = resolveDestinationAccountId(settings.governmentAccount());

        int receivingAccountId = destinationAccountId != null
                ? destinationAccountId : event.getTaxApi().getDefaultTaxAccountId();

        List<TaxCollection> collections = new ArrayList<>();
        for (Map.Entry<Payer, Map<String, Set<String>>> payerEntry : regionsByPayer.entrySet()) {
            Payer payer = payerEntry.getKey();
            Map<String, Set<String>> regions = payerEntry.getValue();

            if (exempt.contains(payer) || payer instanceof Payer.Account account
                    && settings.exemptAccountTypes().includes(account.kind())) {
                continue;
            }

            // Each tax rule is charged once per payer, on the number of that payer's
            // plots which fell to it. Plots matching no rule are untaxed.
            List<Set<String>> plotTagSets = new ArrayList<>(regions.values());
            BigDecimal taxAmount = policy.taxForOwner(plotTagSets);
            if (taxAmount.signum() <= 0) {
                continue;
            }
            int plots = policy.taxablePlotCount(plotTagSets);

            OptionalInt source = payingAccountId(payer, receivingAccountId);
            if (source.isEmpty()) {
                continue;
            }
            int accountId = source.getAsInt();

            byte[] dedupKey = Idempotency.sha256(TaxPayers.dedupKey(payer, periodStart.toEpochMilli()));
            String memo = "Daily property tax (" + plots + " plots)";

            TaxCollection collection = destinationAccountId != null
                    ? TaxCollection.toAccount(accountId, destinationAccountId, taxAmount, TAX_TYPE,
                            memo, SYSTEM_UUID, PLUGIN_SYSTEM, dedupKey)
                    : TaxCollection.toDefaultAccount(accountId, taxAmount, TAX_TYPE,
                            memo, SYSTEM_UUID, PLUGIN_SYSTEM, dedupKey);

            collections.add(collection);
        }

        if (collections.isEmpty()) {
            return;
        }

        List<TaxResult> results = event.getTaxApi().collectBatch(collections);

        long collected = 0;
        long skipped = 0;
        long failed = 0;
        for (TaxResult result : results) {
            if (result.isSuccess()) {
                collected++;
            } else if (result.wasSkipped()) {
                skipped++;
            } else {
                failed++;
                if (result instanceof TaxResult.Failed f) {
                    logger.warning("Property tax collection failure: " + f.errorMessage());
                }
            }
        }
        logger.info("Daily property tax cycle: " + collected + " collected, " + skipped + " skipped, " + failed + " failed");
    }

    /**
     * Resolves the configured government account name to an account ID.
     * Returns {@code null} if the account is not found, causing the collection
     * to fall back to Treasury's default tax account.
     */
    private @Nullable Integer resolveDestinationAccountId(@NotNull String accountName) {
        Account account = treasuryApi.getGovernmentAccountByName(accountName);
        if (account == null) {
            logger.warning("Configured property tax destination '" + accountName
                    + "' not found in Treasury — falling back to Treasury's default tax account");
            return null;
        }
        return account.getAccountId();
    }

    /** @return whether to go on: {@code false} only when the server is stopping */
    private boolean passOnClosedFirms() {
        try {
            closedFirms.get().get(closedFirmsWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (TimeoutException ex) {
            logger.warning("Passing on the plots of closed firms is taking too long; collecting property tax"
                    + " without waiting for it. A closed firm that still holds plots is not charged.");
        } catch (ExecutionException ex) {
            logger.log(Level.WARNING, "Could not pass on the plots of closed firms before collecting property tax."
                    + " A closed firm that still holds plots is not charged.", ex.getCause());
        }
        return true;
    }

    private @NotNull Set<Payer> exemptPayers(@NotNull TaxSettings settings) {
        Set<Payer> exempt = new HashSet<>();
        settings.exemptUuids().forEach(player -> exempt.add(new Payer.Player(player)));
        for (String name : settings.exemptParties()) {
            PartyResolver.Resolution found = switch (PartyName.parse(name)) {
                case PartyName parsed -> parties.apply(parsed);
                case PartyRefusal refusal -> refusal;
            };
            switch (found) {
                case PartyResolver.Resolution.Resolved resolved -> exempt.add(TaxPayers.of(resolved.party()));
                case PartyRefusal refusal -> logger.warning("exempt-parties in taxes.yml: " + refusal.describe()
                        + " was not found or cannot be used, so it is not exempt from property tax");
            }
        }
        return exempt;
    }

    /** @return the account to charge, or empty when nothing is charged, which is logged if it is a problem */
    private @NotNull OptionalInt payingAccountId(@NotNull Payer payer, int receivingAccountId) {
        OptionalInt source = switch (payer) {
            case Payer.Player player -> personalAccountId(player.id());
            case Payer.Account account -> usableAccountId(account);
        };
        return source.isPresent() && source.getAsInt() == receivingAccountId ? OptionalInt.empty() : source;
    }

    private @NotNull OptionalInt personalAccountId(@NotNull UUID player) {
        OptionalInt personal = treasuryApi.getAccountsByOwner(player).stream()
                .filter(account -> account.getAccountType() == AccountType.PERSONAL)
                .mapToInt(Account::getAccountId)
                .findFirst();
        if (personal.isEmpty()) {
            logger.warning("No personal Treasury account found for plot owner " + player + ", skipping property tax");
        }
        return personal;
    }

    private @NotNull OptionalInt usableAccountId(@NotNull Payer.Account payer) {
        Account account = treasuryApi.getAccountById(payer.accountId());
        if (account == null) {
            logger.warning("Treasury account #" + payer.accountId()
                    + " holds plots but does not exist, skipping property tax");
            return OptionalInt.empty();
        }
        Optional<AccountProblem> problem = AccountProblem.of(account, payer.kind());
        if (problem.isPresent()) {
            logger.warning("Treasury account #" + payer.accountId() + " holds plots but cannot be charged ("
                    + problem.get() + "), skipping property tax");
            return OptionalInt.empty();
        }
        return OptionalInt.of(payer.accountId());
    }
}
