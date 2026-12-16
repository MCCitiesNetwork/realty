package io.github.md5sha256.realty.command.util;

import org.incendo.cloud.CommandManager;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.parser.standard.StringParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** What Cloud reads as a party name, through real commands shaped like Realty's. */
class PartyNameCloudTest {

    private CommandManager<Object> manager;
    private final Map<String, Object> seen = new HashMap<>();

    @BeforeEach
    void setUp() {
        manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(),
                CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(Object sender, String permission) {
                return true;
            }
        };
        var realty = manager.commandBuilder("realty");
        manager.command(realty.literal("set").literal("landlord")
                .required("landlord", PartyNameParser.partyName())
                .optional("region", RegionOrFlagParser.of(StringParser.<Object>stringParser()))
                .handler(ctx -> {
                    seen.put("landlord", ctx.get("landlord"));
                    seen.put("region", ctx.<Optional<String>>optional("region").flatMap(r -> r).orElse(null));
                }));
        CommandFlag<String> landlordFlag = CommandFlag.builder("landlord")
                .withComponent(CommandComponent.<Object, String>builder("landlord", PartyNameParser.partyName()))
                .build();
        manager.command(realty.literal("create").literal("leasehold")
                .required("region", StringParser.stringParser())
                .flag(landlordFlag)
                .handler(ctx -> seen.put("landlord", ctx.flags().get(landlordFlag))));
    }

    private void run(String input) {
        manager.commandExecutor().executeCommand(new Object(), input).join();
    }

    @Test
    void aQuotedNameBeforeARegion() {
        run("realty set landlord \"Acme Inc.\" plot1");
        assertEquals("\"Acme Inc.\"", seen.get("landlord"));
        assertEquals("plot1", seen.get("region"));
    }

    @Test
    void aPrefixedQuotedNameAsAFlagValue() {
        run("realty create leasehold plot1 --landlord bus:\"Acme Inc.\"");
        assertEquals("bus:\"Acme Inc.\"", seen.get("landlord"));
    }
}
