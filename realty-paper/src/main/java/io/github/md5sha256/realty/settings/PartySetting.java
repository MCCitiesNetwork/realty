package io.github.md5sha256.realty.settings;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver.Resolution;
import io.github.md5sha256.realty.party.PartyType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * A party named in {@code settings.yml} or {@code fees.yml}: a {@code name}, read as a party name is on
 * the command line but needing no quotes, with an optional {@code type} (player, government,
 * business, system or group). Without a type, the name is looked up as every type the setting
 * accepts. A player may be given by {@code uuid} instead.
 */
@ConfigSerializable
public record PartySetting(@Nullable String name, @Nullable UUID uuid, @Nullable PartyType type) {

    /**
     * Configurate builds an empty setting for a key that is absent from the file; that is the same
     * as the key not being set.
     */
    static @Nullable PartySetting nullIfEmpty(@Nullable PartySetting setting) {
        return setting != null && setting.name() == null && setting.uuid() == null && setting.type() == null
                ? null : setting;
    }

    /**
     * Resolves this party; a failure is added to {@code errors} and gives an empty result. A bare
     * name that is found as anything but a player is added to {@code warnings}: before names had
     * prefixes it could only be a player, so a file written then may now name another party.
     *
     * @param lookup resolves a name as the setting takes it, such as
     *               {@code name -> resolver.resolve(name, PartyType.ALL, null)}, as the console
     */
    public @NotNull Optional<Party> resolve(@NotNull String key, @NotNull Function<PartyName, Resolution> lookup,
                                           @NotNull List<String> errors, @NotNull List<String> warnings) {
        boolean mayBePlayer = type == null || type == PartyType.PLAYER;
        if (mayBePlayer && uuid != null) {
            return Optional.of(Party.personal(uuid));
        }
        if (name == null || name.isBlank()) {
            errors.add(key + " needs a name" + (mayBePlayer ? " or a uuid" : ""));
            return Optional.empty();
        }
        PartyName partyName;
        switch (PartyName.fromSetting(type, name)) {
            case PartyName parsed -> partyName = parsed;
            case PartyRefusal refusal -> {
                errors.add(key + " could not be read: " + refusal.describe());
                return Optional.empty();
            }
        }
        return switch (lookup.apply(partyName)) {
            case Resolution.Resolved resolved -> {
                if (partyName instanceof PartyName.Bare) {
                    warnIfNotAPlayer(key, resolved, warnings);
                }
                yield Optional.of(resolved.party());
            }
            case PartyRefusal refusal -> {
                errors.add(key + " could not be resolved: " + refusal.describe());
                yield Optional.empty();
            }
        };
    }

    private void warnIfNotAPlayer(@NotNull String key, @NotNull Resolution.Resolved resolved,
                                  @NotNull List<String> warnings) {
        PartyType found = switch (resolved.party()) {
            case Party.Personal _ -> PartyType.PLAYER;
            case Party.Account account -> PartyType.of(account.kind());
            case Party.Group _ -> PartyType.GROUP;
        };
        if (found == PartyType.PLAYER) {
            return;
        }
        warnings.add(key + " '" + name + "' has no type, and was found as " + resolved.name().typed()
                + ". A name with no type used to mean a player. To keep this party, add 'type: " + found.typeName()
                + "'; if you mean a player, add 'type: player'.");
    }
}
