package io.github.md5sha256.realty.settings;

import io.github.md5sha256.realty.command.util.PartyType;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.UUID;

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
}
