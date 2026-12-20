package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import org.bukkit.Server;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Building {@link PartySuggestions}' providers and {@link PartyResolver} on a server without Treasury. A lambda that
 * captures a {@code TreasuryApi} loads that class when it is created, null or not, so a provider
 * built that way fails Realty's enable with {@code NoClassDefFoundError} whenever Treasury is not
 * installed. The test classpath always has Treasury, so these load the classes under test through a
 * class loader that cannot see it.
 *
 * <p>The calls go through {@link Caller} rather than reflection on the classes under test: reflecting
 * over their methods loads every parameter type, Treasury's included, whereas an ordinary call, as
 * Realty makes, does not.
 */
class PartyWithoutTreasuryTest {

    private static final String TREASURY_PACKAGE = "io.paradaux.treasury.";

    @Test
    void theLoaderHidesTreasury() throws Exception {
        try (URLClassLoader loader = withoutTreasury()) {
            Class<?> treasuryApi = Class.forName(TREASURY_PACKAGE + "api.TreasuryApi", false,
                    getClass().getClassLoader());
            Assertions.assertThrows(ClassNotFoundException.class,
                    () -> loader.loadClass(treasuryApi.getName()), "the loader must hide Treasury");
        }
    }

    /** Every suggestion provider is built and asked, as a client typing would. */
    @Test
    void suggestionsRunWithoutTreasury() throws Exception {
        try (URLClassLoader loader = withoutTreasury()) {
            Assertions.assertEquals(List.of(List.of(), List.of(), List.of()), call(loader, "suggestions"));
        }
    }

    /** Every form of name is resolved: a player name, and each form that needs Treasury. */
    @Test
    void resolverRunsWithoutTreasury() throws Exception {
        try (URLClassLoader loader = withoutTreasury()) {
            Assertions.assertEquals(List.of(
                            "party.not-found", "party.player-not-found",
                            "party.requires-treasury", "party.requires-treasury", "party.requires-treasury",
                            "party.requires-treasury", "party.requires-treasury", "party.requires-treasury"),
                    call(loader, "resolver"));
        }
    }

    private static Object call(ClassLoader loader, String name) throws Exception {
        Method method = loader.loadClass(Caller.class.getName()).getMethod(name);
        try {
            return method.invoke(null);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof NoClassDefFoundError error) {
                Assertions.fail(name + " needs Treasury", error);
            }
            throw ex;
        }
    }

    /**
     * Calls in as Realty does, with no Treasury type in its own signatures. Returns only JDK types,
     * which both class loaders share.
     */
    public static final class Caller {

        private static final Executor DIRECT = Runnable::run;

        /** A stand-in for {@code type} whose every method returns an empty list, or null. */
        private static <T> T empty(Class<T> type) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                    (proxy, method, args) -> method.getReturnType().isAssignableFrom(List.class) ? List.of() : null));
        }

        public static Object suggestions() {
            PartySuggestions suggestions = new PartySuggestions(empty(Server.class), null, FirmLookup.NONE,
                    empty(RealtyBackend.class), DIRECT, Clock.systemUTC());
            List<Object> results = new ArrayList<>();
            for (SuggestionProvider<Source> provider : List.of(suggestions.parties(), suggestions.accounts(), suggestions.groups())) {
                results.add(List.copyOf((Collection<?>) provider.suggestionsFuture(null,
                        CommandInput.empty()).join()));
            }
            return results;
        }

        public static Object resolver() {
            PartyResolver resolver = new PartyResolver(empty(Server.class), null, empty(RealtyBackend.class),
                    FirmLookup.NONE, HoldingAccount.none("no Treasury"));
            List<String> keys = new ArrayList<>();
            for (String typed : List.of("Steve", "plr:Steve", "gov:Interior", "bus:Acme", "sys:Mint",
                    "grp:mayors", "#12", "gov:#12")) {
                PartyName name = (PartyName) PartyName.parse(typed);
                keys.add(((PartyRefusal) resolver.resolve(name, PartyType.ALL, null)).messageKey());
            }
            return keys;
        }
    }

    /**
     * Every entry of the test classpath except Treasury, loaded child-first so the classes under test
     * and everything it links against come from here rather than the application class loader.
     */
    private static URLClassLoader withoutTreasury() throws MalformedURLException {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!new File(entry).getName().startsWith("treasury-api")) {
                urls.add(new File(entry).toURI().toURL());
            }
        }
        return new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
    }
}
