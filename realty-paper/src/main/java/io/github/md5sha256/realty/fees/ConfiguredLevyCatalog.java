package io.github.md5sha256.realty.fees;

import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.LevyCatalog;
import io.github.md5sha256.realty.api.LevyDefinition;
import io.github.md5sha256.realty.api.LevyRule;
import io.github.md5sha256.realty.api.LevyTier;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyResolver.Resolution;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.settings.FeeSettings;
import io.github.md5sha256.realty.settings.LevyRuleSetting;
import io.github.md5sha256.realty.settings.LevySetting;
import io.github.md5sha256.realty.settings.LevyTierSetting;
import io.github.md5sha256.realty.settings.PartySetting;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** The levies of {@code fees.yml}, compiled. */
public final class ConfiguredLevyCatalog implements LevyCatalog {

    private final Map<String, LevyDefinition> levies;
    private final @Nullable LevyDefinition defaultLevy;

    private ConfiguredLevyCatalog(@NotNull Map<String, LevyDefinition> levies, @Nullable LevyDefinition defaultLevy) {
        this.levies = levies;
        this.defaultLevy = defaultLevy;
    }

    @Override
    public @NotNull Optional<LevyDefinition> find(@NotNull String name) {
        return Optional.ofNullable(this.levies.get(name.toLowerCase(Locale.ROOT)));
    }

    @Override
    public @NotNull Optional<LevyDefinition> defaultLevy() {
        return Optional.ofNullable(this.defaultLevy);
    }

    /**
     * The chosen levy names {@code catalog} does not define, as when a levy was removed from
     * fees.yml while plots or authorities still chose it. Each is reported once, in the order given.
     */
    public static @NotNull List<String> missingChoices(@NotNull LevyCatalog catalog,
                                                       @NotNull List<String> chosenNames) {
        LinkedHashSet<String> missing = new LinkedHashSet<>();
        for (String name : chosenNames) {
            if (catalog.find(name).isEmpty()) {
                missing.add(name);
            }
        }
        return List.copyOf(missing);
    }

    @Override
    public @NotNull List<LevyDefinition> all() {
        return List.copyOf(this.levies.values());
    }

    /**
     * A compiled catalog, what is wrong with fees.yml, and what may not be as meant, one line each, for
     * the caller to log.
     */
    public record Compiled(@NotNull LevyCatalog catalog, @NotNull List<String> errors,
                           @NotNull List<String> warnings) {

        public Compiled {
            errors = List.copyOf(errors);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * Compiles {@code settings}. A levy that is unnamed, has no {@code paid-by}, repeats a name or
     * has a recipient that does not resolve is dropped with an error. More than one default levy
     * gives {@link LevyCatalog#EMPTY}. Does blocking I/O when a recipient names an account or a
     * player, once for each distinct name, however many levies it pays.
     */
    public static @NotNull Compiled compile(@NotNull FeeSettings settings, @NotNull PartyResolver resolver) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        // Several levies often pay one recipient; a bare name costs up to one lookup per party type.
        Map<PartyName, Resolution> resolved = new HashMap<>();
        Function<PartyName, Resolution> lookup =
                name -> resolved.computeIfAbsent(name, n -> resolver.resolve(n, PartyType.ALL, null));
        long defaults = settings.levies().stream().filter(LevySetting::isDefault).count();
        if (defaults > 1) {
            errors.add("fees.yml marks " + defaults + " levies as default, and at most one may be. "
                    + "No levies are loaded.");
            return new Compiled(LevyCatalog.EMPTY, errors, warnings);
        }
        Map<String, LevyDefinition> levies = new LinkedHashMap<>();
        LevyDefinition defaultLevy = null;
        for (LevySetting setting : settings.levies()) {
            LevyDefinition levy = compileLevy(setting, lookup, errors, warnings);
            if (levy == null) {
                continue;
            }
            String key = levy.name().toLowerCase(Locale.ROOT);
            if (levies.containsKey(key)) {
                errors.add("fees.yml defines the levy '" + levy.name() + "' more than once; the later one is dropped");
                continue;
            }
            levies.put(key, levy);
            if (levy.isDefault()) {
                defaultLevy = levy;
            }
        }
        return new Compiled(new ConfiguredLevyCatalog(Map.copyOf(levies), defaultLevy), errors, warnings);
    }

    private static @Nullable LevyDefinition compileLevy(@NotNull LevySetting setting,
                                                        @NotNull Function<PartyName, Resolution> lookup,
                                                        @NotNull List<String> errors,
                                                        @NotNull List<String> warnings) {
        String name = setting.name();
        if (name == null || name.isBlank()) {
            errors.add("fees.yml has a levy with no name; it is dropped");
            return null;
        }
        FeeSide paidBy = setting.paidBy();
        if (paidBy == null) {
            errors.add("fees.yml levy '" + name + "' has no paid-by (buyer or seller); it is dropped");
            return null;
        }
        Party recipient = null;
        PartySetting recipientSetting;
        try {
            recipientSetting = recipientSetting(setting.recipient());
        } catch (SerializationException ex) {
            errors.add("fees.yml levy '" + name + "' has an invalid recipient (" + ex.getMessage()
                    + "); it is dropped");
            return null;
        }
        if (recipientSetting != null) {
            recipient = recipientSetting.resolve("levy '" + name + "' recipient", lookup, errors, warnings)
                    .orElse(null);
            if (recipient == null) {
                errors.add("fees.yml levy '" + name + "' is dropped because its recipient does not resolve");
                return null;
            }
        }
        List<LevyRule> rules = new ArrayList<>();
        for (LevyRuleSetting rule : setting.rules()) {
            List<LevyTier> tiers = new ArrayList<>();
            for (LevyTierSetting tier : rule.tiers()) {
                double percent = tier.percent();
                if (Double.isNaN(percent) || percent < 0 || percent > 100 || tier.fromPlots() < 0) {
                    errors.add("fees.yml levy '" + name + "' has a tier with from-plots " + tier.fromPlots()
                            + " and percent " + percent + "; from-plots must be 0 or more and percent from 0 to 100."
                            + " The levy is dropped");
                    return null;
                }
                tiers.add(new LevyTier(tier.fromPlots(), percent));
            }
            rules.add(new LevyRule(new LinkedHashSet<>(rule.match().all()),
                    new LinkedHashSet<>(rule.match().any()), tiers));
        }
        return new LevyDefinition(name, setting.enabled(), setting.isDefault(), paidBy, recipient,
                setting.authorityKind(), rules);
    }

    /**
     * @return {@code null} for the plot's authority (omitted, or the string {@code authority}),
     * else the party the value names.
     * @throws SerializationException if a map value is not a valid party.
     */
    private static @Nullable PartySetting recipientSetting(@Nullable ConfigurationNode node)
            throws SerializationException {
        if (node == null || node.virtual() || node.raw() == null) {
            return null;
        }
        if (node.isMap()) {
            PartySetting party = node.get(PartySetting.class);
            if (party == null || party.name() == null && party.uuid() == null && party.type() == null) {
                throw new SerializationException("it needs a name or a uuid (or write 'authority')");
            }
            if (party.type() == null && party.uuid() == null && party.name() != null
                    && party.name().trim().equalsIgnoreCase("authority")) {
                return null;
            }
            return party;
        }
        String text = node.getString();
        if (text == null || text.isBlank()) {
            throw new SerializationException("it is not a name or a map");
        }
        return text.trim().equalsIgnoreCase("authority") ? null : new PartySetting(text.trim(), null, null);
    }
}
