package io.github.md5sha256.realty.settings;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ConfigDefaultsTest {

    private static ConfigurationNode yaml(String text) throws ConfigurateException {
        return YamlConfigurationLoader.builder().buildAndLoadString(text);
    }

    private static final String SETTINGS_DEFAULTS = """
            default-leasehold-landlord: { name: GovSecurity, type: government }
            date-format: d MMMM yyyy
            """;

    @Test
    void topLevelKeys_keepsASettingTheOperatorWroteWhole() throws ConfigurateException {
        ConfigurationNode existing = yaml("default-leasehold-landlord: { name: \"bus:Acme\" }\n");

        ConfigDefaults.mergeTopLevelKeys(existing, yaml(SETTINGS_DEFAULTS));

        ConfigurationNode landlord = existing.node("default-leasehold-landlord");
        Assertions.assertEquals("bus:Acme", landlord.node("name").getString());
        Assertions.assertTrue(landlord.node("type").virtual(), "the default's type was added to the operator's setting");
    }

    @Test
    void topLevelKeys_addsASettingTheFileLacks() throws ConfigurateException {
        ConfigurationNode existing = yaml("date-format: yyyy\n");

        ConfigDefaults.mergeTopLevelKeys(existing, yaml(SETTINGS_DEFAULTS));

        Assertions.assertEquals("yyyy", existing.node("date-format").getString());
        Assertions.assertEquals("GovSecurity", existing.node("default-leasehold-landlord", "name").getString());
        Assertions.assertEquals("government", existing.node("default-leasehold-landlord", "type").getString());
    }

    @Test
    void everyKey_addsAKeyInsideASectionTheFileHas() throws ConfigurateException {
        ConfigurationNode existing = yaml("party:\n    not-found: Old text\n");

        ConfigDefaults.mergeEveryKey(existing, yaml("party:\n    not-found: New text\n    empty-name: Write a name\n"));

        Assertions.assertEquals("Old text", existing.node("party", "not-found").getString());
        Assertions.assertEquals("Write a name", existing.node("party", "empty-name").getString());
    }
}
