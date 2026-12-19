package io.github.md5sha256.realty.settings;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

import java.util.Map;

/**
 * Adds to a config file what its shipped defaults have and the file lacks, such as a key added in a
 * newer version. What the file already has is never changed.
 */
public final class ConfigDefaults {

    private ConfigDefaults() {}

    /**
     * Adds every key the file lacks, at any depth: for a file of sections that each gain keys, such
     * as messages.yml.
     */
    public static void mergeEveryKey(@NotNull ConfigurationNode existing, @NotNull ConfigurationNode defaults) {
        existing.mergeFrom(defaults);
    }

    /**
     * Adds each top-level key the file lacks, and nothing inside a key it has: for a file whose every
     * key is one setting, such as settings.yml. A setting the operator wrote is theirs whole; a key
     * from the default's value would change what it means, as a default's {@code type: government}
     * would turn the operator's {@code { name: "bus:Acme" }} into a government account.
     */
    public static void mergeTopLevelKeys(@NotNull ConfigurationNode existing, @NotNull ConfigurationNode defaults) {
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : defaults.childrenMap().entrySet()) {
            ConfigurationNode setting = existing.node(entry.getKey());
            if (setting.virtual()) {
                setting.from(entry.getValue());
            }
        }
    }
}
