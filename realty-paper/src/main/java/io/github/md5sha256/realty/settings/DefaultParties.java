package io.github.md5sha256.realty.settings;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The default parties of {@code settings.yml}, resolved. A default that could not be resolved is
 * {@code null} and has a line in {@code errors}; the commands that need it refuse to run.
 *
 * @param freeholdTitleholder           any party, or {@code null} for a region with no titleholder
 * @param freeholdTitleholderUnresolved whether a default titleholder is set but could not be
 *                                      resolved. {@code freeholdTitleholder} is then {@code null},
 *                                      and a command must refuse rather than create a freehold
 *                                      that nobody holds.
 * @param escrow                        the player whose account holds instalments on Vault, or
 *                                      {@code null} when none is set or it could not be resolved
 * @param warnings                      a line for each default that resolved, but perhaps not to
 *                                      the party the operator meant
 */
public record DefaultParties(@Nullable Party freeholdAuthority,
                             @Nullable Party leaseholdLandlord,
                             @Nullable Party freeholdTitleholder,
                             boolean freeholdTitleholderUnresolved,
                             @Nullable UUID escrow,
                             @NotNull List<String> errors,
                             @NotNull List<String> warnings) {

    private static final String AUTHORITY_KEY = "default-freehold-authority";
    private static final String LANDLORD_KEY = "default-leasehold-landlord";
    private static final String TITLEHOLDER_KEY = "default-freehold-titleholder";
    private static final String ESCROW_KEY = "escrow";

    /** No default is resolved yet, so every command that needs one refuses. */
    public static @NotNull DefaultParties unresolved() {
        return new DefaultParties(null, null, null, true, null, List.of(), List.of());
    }

    /**
     * Does blocking I/O when a setting names an account or a player by name; call it on the
     * database executor.
     */
    public static @NotNull DefaultParties resolve(@NotNull Settings settings, @NotNull PartyResolver resolver) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Party authority = resolveRequired(AUTHORITY_KEY, settings.defaultFreeholdAuthority(), resolver, errors, warnings);
        Party landlord = resolveRequired(LANDLORD_KEY, settings.defaultLeaseholdLandlord(), resolver, errors, warnings);
        PartySetting titleholderSetting = settings.defaultFreeholdTitleholder();
        Party titleholder = titleholderSetting == null ? null
                : resolveRequired(TITLEHOLDER_KEY, titleholderSetting, resolver, errors, warnings);
        boolean titleholderUnresolved = titleholderSetting != null && titleholder == null;
        UUID escrow = resolvePlayer(ESCROW_KEY, settings.escrow(), resolver, errors, warnings);
        return new DefaultParties(authority, landlord, titleholder, titleholderUnresolved, escrow,
                List.copyOf(errors), List.copyOf(warnings));
    }

    private static @Nullable Party resolveRequired(@NotNull String key, @Nullable PartySetting setting,
                                                   @NotNull PartyResolver resolver, @NotNull List<String> errors,
                                                   @NotNull List<String> warnings) {
        if (setting == null) {
            errors.add(key + " is not set");
            return null;
        }
        return setting.resolve(key, name -> resolver.resolve(name, PartyType.ALL, null), errors, warnings).orElse(null);
    }

    /** A setting that names a player only, or nobody. */
    private static @Nullable UUID resolvePlayer(@NotNull String key, @Nullable PartySetting setting,
                                                @NotNull PartyResolver resolver, @NotNull List<String> errors,
                                                @NotNull List<String> warnings) {
        if (setting == null) {
            return null;
        }
        return setting.resolve(key, name -> resolver.resolve(name, PartyType.PLAYERS, null), errors, warnings)
                .flatMap(Party::playerUuidOf)
                .orElse(null);
    }
}
