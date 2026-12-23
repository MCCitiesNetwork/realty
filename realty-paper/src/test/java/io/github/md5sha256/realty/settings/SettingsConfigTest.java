package io.github.md5sha256.realty.settings;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.SimpleDateFormatSerializer;
import io.github.md5sha256.realty.party.PartyType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;

/**
 * Guards the shipped settings.yml: it is loaded exactly as the plugin loads it.
 */
class SettingsConfigTest {

    private static ConfigurationNode loadShipped() throws IOException {
        try (InputStream in = SettingsConfigTest.class.getResourceAsStream("/settings.yml")) {
            Assertions.assertNotNull(in, "settings.yml is missing from the plugin resources");
            // The same serializer the plugin's loader registers for date-format.
            return YamlConfigurationLoader.builder()
                    .defaultOptions(options -> options.serializers(builder -> builder
                            .register(SimpleDateFormat.class, SimpleDateFormatSerializer.INSTANCE)))
                    .source(() -> new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
                    .build()
                    .load();
        }
    }

    @Test
    void accountManagers_defaultsToMembers() throws IOException {
        Settings settings = loadShipped().get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertEquals(AccountManagers.MEMBERS, settings.accountManagers());
    }

    @Test
    void accountManagers_readsAuthorizers() throws IOException {
        ConfigurationNode node = loadShipped();
        node.node("account-managers").set("authorizers");

        Settings settings = node.get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertEquals(AccountManagers.AUTHORIZERS, settings.accountManagers());
    }

    @Test
    void accountManagers_absentKeyMeansMembers() throws IOException {
        ConfigurationNode node = loadShipped();
        node.removeChild("account-managers");

        Settings settings = node.get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertEquals(AccountManagers.MEMBERS, settings.accountManagers());
    }

    @Test
    void plotAccessSync_isEveryFiveMinutes_andAtMostOnceAMinute() throws IOException {
        Settings shipped = loadShipped().get(Settings.class);
        Assertions.assertNotNull(shipped);
        Assertions.assertEquals(300, shipped.plotAccessSyncSeconds());

        ConfigurationNode node = loadShipped();
        node.node("plot-access-sync-seconds").set(59);
        Settings raised = node.get(Settings.class);
        Assertions.assertNotNull(raised);
        Assertions.assertEquals(60, raised.plotAccessSyncSeconds());
    }

    @Test
    void packagedDefaults_nameAGovernmentAccount() throws IOException {
        Settings settings = loadShipped().get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertEquals(new PartySetting("GovSecurity", null, PartyType.GOVERNMENT),
                settings.defaultFreeholdAuthority());
        Assertions.assertEquals(new PartySetting("GovSecurity", null, PartyType.GOVERNMENT),
                settings.defaultLeaseholdLandlord());
        Assertions.assertNull(settings.defaultFreeholdTitleholder());
    }

    @Test
    void typePlayer_isRead() throws IOException {
        ConfigurationNode node = loadShipped();
        node.node("default-freehold-titleholder", "name").set("Steve");
        node.node("default-freehold-titleholder", "type").set("player");

        Settings settings = node.get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertEquals(new PartySetting("Steve", null, PartyType.PLAYER), settings.defaultFreeholdTitleholder());
    }

    @Test
    void oldUuidKeys_areNotRead() throws IOException {
        ConfigurationNode node = loadShipped();
        node.removeChild("default-freehold-authority");
        node.node("default-freehold-authority-uuid").set("00000000-0000-0000-0000-000000000000");

        Settings settings = node.get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertNull(settings.defaultFreeholdAuthority());
    }

    @Test
    void aPlayerByUuid_hasNoType() throws IOException {
        ConfigurationNode node = loadShipped();
        node.node("default-freehold-titleholder", "uuid").set("11111111-1111-1111-1111-111111111111");

        Settings settings = node.get(Settings.class);

        Assertions.assertNotNull(settings);
        Assertions.assertNotNull(settings.defaultFreeholdTitleholder());
        Assertions.assertNull(settings.defaultFreeholdTitleholder().type());
        Assertions.assertEquals(java.util.UUID.fromString("11111111-1111-1111-1111-111111111111"),
                settings.defaultFreeholdTitleholder().uuid());
    }
}
