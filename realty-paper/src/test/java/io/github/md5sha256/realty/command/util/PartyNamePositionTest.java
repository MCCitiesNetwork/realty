package io.github.md5sha256.realty.command.util;

import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.setting.ManagerSetting;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Where a party name and the flags around it may stand in {@code /realty set landlord <name> [region]}
 * and {@code /realty list [owned|authority|landlord|rented] [name] [--page <n>]}. The manager parses
 * as the one {@code Realty} builds: no manager setting is changed. The region argument is a
 * {@link RegionOrFlagParser} around a stand-in that takes any word as a region.
 */
class PartyNamePositionTest {

    private record Parsed(String landlord, Optional<String> region) {}

    private final AtomicReference<CommandContext<Object>> last = new AtomicReference<>();
    /** Which list command ran: {@code ""} or the category, such as {@code "owned"}. */
    private final AtomicReference<String> listCategory = new AtomicReference<>();
    private CommandManager<Object> manager;

    private CommandManager<Object> manager(boolean liberalFlagParsing) {
        CommandManager<Object> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(),
                CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(Object sender, String permission) {
                return true;
            }
        };
        manager.settings().set(ManagerSetting.LIBERAL_FLAG_PARSING, liberalFlagParsing);
        manager.command(manager.commandBuilder("set")
                .literal("landlord")
                .required("landlord", PartyNameParser.partyName())
                .optional("region", RegionOrFlagParser.of(StringParser.<Object>stringParser()))
                .handler(last::set));
        // Shaped like /realty register leasehold, whose max-extensions argument accepts -1.
        manager.command(manager.commandBuilder("register")
                .literal("leasehold")
                .required("maxextensions", IntegerParser.integerParser(-1))
                .flag(CommandFlag.builder("landlord")
                        .withComponent(CommandComponent.<Object, String>builder("landlord", PartyNameParser.partyName())))
                .optional("region", StringParser.stringParser())
                .handler(last::set));
        // Shaped like /realty list [owned|authority|landlord|rented] [name] [--page <n>].
        Command.Builder<Object> list = manager.commandBuilder("list");
        for (String category : List.of("", "owned", "authority", "landlord", "rented")) {
            manager.command((category.isEmpty() ? list : list.literal(category))
                    .optional("name", RegionOrFlagParser.of(PartyNameParser.<Object>partyName()))
                    .flag(CommandFlag.builder("page").withComponent(IntegerParser.integerParser(1)))
                    .handler(ctx -> {
                        listCategory.set(category);
                        last.set(ctx);
                    }));
        }
        return manager;
    }

    @BeforeEach
    void setUp() {
        manager = manager(false);
    }

    private CommandContext<Object> run(String input) {
        manager.commandExecutor().executeCommand(new Object(), input).join();
        return last.get();
    }

    private Parsed parse(String input) {
        CommandContext<Object> ctx = run(input);
        Optional<String> region = ctx.<Optional<String>>optional("region").flatMap(Function.identity());
        return new Parsed(ctx.get("landlord"), region);
    }

    @Test
    void prefixedNameWithoutARegion_parses() {
        Assertions.assertEquals(new Parsed("gov:Gov", Optional.empty()), parse("set landlord gov:Gov"));
    }

    @Test
    void prefixedNameWithARegion_parses() {
        Assertions.assertEquals(new Parsed("gov:Gov", Optional.of("myregion")), parse("set landlord gov:Gov myregion"));
    }

    @Test
    void bareNameNoRegion_parses() {
        Assertions.assertEquals(new Parsed("Steve", Optional.empty()), parse("set landlord Steve"));
    }

    @Test
    void bareNameWithRegion_parses() {
        Assertions.assertEquals(new Parsed("Steve", Optional.of("myregion")), parse("set landlord Steve myregion"));
    }

    @Test
    void quotedNameWithRegion_parses() {
        Assertions.assertEquals(new Parsed("\"Acme Inc.\"", Optional.of("myregion")),
                parse("set landlord \"Acme Inc.\" myregion"));
    }

    @Test
    void anOldTypeFlag_isRefused() {
        Assertions.assertThrows(CompletionException.class, () -> parse("set landlord Gov --government"));
    }

    @Test
    void negativeMaxExtensions_parses() {
        CommandContext<Object> ctx = run("register leasehold -1 myregion --landlord bus:Acme");
        Assertions.assertEquals(-1, ctx.<Integer>get("maxextensions"));
        Assertions.assertEquals("bus:Acme", ctx.flags().getValue("landlord", null));
    }

    @Test
    void aPrefixedQuotedNameAsAFlagValue_parses() {
        CommandContext<Object> ctx = run("register leasehold -1 myregion --landlord bus:\"Acme Inc.\"");
        Assertions.assertEquals("bus:\"Acme Inc.\"", ctx.flags().getValue("landlord", null));
        Assertions.assertEquals("myregion", ctx.<String>get("region"));
    }

    @Test
    void liberalFlagParsing_wouldTakeMinusOneForAFlag() {
        // Why that setting stays off: it would read the -1 that means "unlimited" as a flag.
        manager = manager(true);
        Assertions.assertThrows(CompletionException.class,
                () -> run("register leasehold -1 myregion --landlord bus:Acme"));
    }

    private record Listed(String category, Optional<String> name, Integer page) {}

    private Listed list(String input) {
        CommandContext<Object> ctx = run(input);
        Optional<String> name = ctx.<Optional<String>>optional("name").flatMap(Function.identity());
        return new Listed(listCategory.get(), name, ctx.flags().getValue("page", null));
    }

    @Test
    void listWithoutAName_acceptsThePageFlag() {
        Assertions.assertEquals(new Listed("", Optional.empty(), 2), list("list --page 2"));
    }

    @Test
    void listWithAPrefixedName() {
        Assertions.assertEquals(new Listed("", Optional.of("gov:GovSecurity"), null), list("list gov:GovSecurity"));
    }

    @Test
    void listCategoryWithAName_andThePageFlag() {
        Assertions.assertEquals(new Listed("owned", Optional.of("gov:GovSecurity"), 2),
                list("list owned gov:GovSecurity --page 2"));
    }

    @Test
    void listWithAPlayerName() {
        Assertions.assertEquals(new Listed("", Optional.of("Steve"), null), list("list Steve"));
    }

    @Test
    void listLandlordWithAQuotedName() {
        Assertions.assertEquals(new Listed("landlord", Optional.of("\"Acme Inc.\""), null),
                list("list landlord \"Acme Inc.\""));
    }

    @Test
    void listAuthorityWithAName_andThePageFlag() {
        Assertions.assertEquals(new Listed("authority", Optional.of("grp:police"), 3),
                list("list authority grp:police --page 3"));
    }

    @Test
    void listAuthorityAndLandlordAlone_areCategoriesNotNames() {
        Assertions.assertEquals(new Listed("authority", Optional.empty(), null), list("list authority"));
        Assertions.assertEquals(new Listed("landlord", Optional.empty(), 2), list("list landlord --page 2"));
    }

    @Test
    void listCategoryAlone_isTheCategoryNotAName() {
        Assertions.assertEquals(new Listed("rented", Optional.empty(), null), list("list rented"));
    }
}
