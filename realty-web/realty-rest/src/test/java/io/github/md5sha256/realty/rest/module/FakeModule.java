package io.github.md5sha256.realty.rest.module;

import io.javalin.Javalin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** A stand-in for the query-service module's HTTP surface. */
final class FakeModule {

    static final String SECRET = "hunter2";
    static final UUID WORLD = UUID.fromString("8f4d0000-0000-0000-0000-000000000001");
    static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    static final UUID BEDROCK = UUID.fromString("00000000-0000-0000-0009-01f64f65c7e1");
    static final int GOV_SECURITY = 42;

    final List<String> receivedBodies = new CopyOnWriteArrayList<>();
    private final long stallMillis;

    FakeModule(long stallMillis) {
        this.stallMillis = stallMillis;
    }

    @NotNull Javalin app() {
        // Javalin 7 removed routing methods from Javalin itself; they now live on
        // config.routes inside create(), so every route is registered here instead of on
        // the instance returned by create().
        return Javalin.create(config -> {
            config.startup.showJavalinBanner = false;
            config.routes.before(ctx -> {
                if (!SECRET.equals(ctx.header("X-Realty-Secret"))) {
                    ctx.status(401).json(Map.of("error", "UNAUTHORIZED", "message", "nope"));
                    ctx.skipRemainingHandlers();
                }
                if (this.stallMillis > 0) {
                    Thread.sleep(this.stallMillis);
                }
            });
            config.routes.get("/health", ctx -> ctx.json(Map.of("status", "ok")));
            config.routes.get("/regions/{worldId}/{regionId}/dimensions", ctx -> {
                if (ctx.pathParam("worldId").equals(WORLD.toString())
                        && (ctx.pathParam("regionId").equals("downtown_plot_14")
                        || ctx.pathParam("regionId").equals("plot+1"))) {
                    ctx.result("{\"shape\":\"POLYGONAL\",\"minY\":62,\"maxY\":140,\"points\":["
                            + "{\"x\":104,\"z\":-88},{\"x\":131,\"z\":-88},{\"x\":131,\"z\":-61},{\"x\":104,\"z\":-61}]}")
                            .contentType("application/json");
                } else {
                    ctx.status(404).json(Map.of("error", "REGION_NOT_FOUND", "message", "no"));
                }
            });
            config.routes.post("/players/names", ctx -> {
                this.receivedBodies.add(ctx.body());
                StringBuilder players = new StringBuilder();
                for (String id : idsIn(ctx.body())) {
                    if (!players.isEmpty()) {
                        players.append(',');
                    }
                    String name = id.equals(NOTCH.toString()) ? "\"Notch\""
                            : id.equals(BEDROCK.toString()) ? "\".Cool Guy 123\"" : "null";
                    players.append("{\"id\":\"").append(id).append("\",\"name\":").append(name).append('}');
                }
                ctx.result("{\"players\":[" + players + "]}").contentType("application/json");
            });
            config.routes.post("/accounts/names", ctx -> {
                this.receivedBodies.add(ctx.body());
                StringBuilder accounts = new StringBuilder();
                for (String id : numbersIn(ctx.body())) {
                    if (!accounts.isEmpty()) {
                        accounts.append(',');
                    }
                    String name = id.equals(String.valueOf(GOV_SECURITY)) ? "\"GovSecurity\"" : "null";
                    accounts.append("{\"id\":").append(id).append(",\"name\":").append(name).append('}');
                }
                ctx.result("{\"accounts\":[" + accounts + "]}").contentType("application/json");
            });
            config.routes.post("/accounts/firms", ctx -> {
                this.receivedBodies.add(ctx.body());
                ctx.result("{\"accounts\":[{\"id\":7,\"name\":\"Acme\"},{\"id\":42,\"name\":null}]}")
                        .contentType("application/json");
            });
            config.routes.post("/players/uuids", ctx -> {
                this.receivedBodies.add(ctx.body());
                String body = ctx.body();
                String player = body.contains("\"Notch\"")
                        ? "{\"id\":\"" + NOTCH + "\",\"name\":\"Notch\"}"
                        : body.contains("\".Cool Guy 123\"")
                        ? "{\"id\":\"" + BEDROCK + "\",\"name\":\".Cool Guy 123\"}"
                        : "{\"id\":null,\"name\":\"nobody\"}";
                ctx.result("{\"players\":[" + player + "]}").contentType("application/json");
            });
        });
    }

    /** Pulls the quoted strings out of {@code {"ids":["…","…"]}} without a JSON library. */
    private static @NotNull List<String> idsIn(@NotNull String body) {
        List<String> ids = new ArrayList<>();
        int from = body.indexOf('[');
        int to = body.lastIndexOf(']');
        if (from < 0 || to < from) {
            return ids;
        }
        for (String part : body.substring(from + 1, to).split(",")) {
            String trimmed = part.trim();
            if (trimmed.length() >= 2) {
                ids.add(trimmed.substring(1, trimmed.length() - 1));
            }
        }
        return ids;
    }

    /** Pulls the numbers out of {@code {"ids":[42,77]}} without a JSON library. */
    private static @NotNull List<String> numbersIn(@NotNull String body) {
        List<String> ids = new ArrayList<>();
        int from = body.indexOf('[');
        int to = body.lastIndexOf(']');
        if (from < 0 || to < from) {
            return ids;
        }
        for (String part : body.substring(from + 1, to).split(",")) {
            if (!part.isBlank()) {
                ids.add(part.trim());
            }
        }
        return ids;
    }

    /** A minimal app returning a malformed player id from both batch routes, to exercise defensive parsing. */
    static @NotNull Javalin malformedIdApp() {
        return Javalin.create(config -> {
            config.startup.showJavalinBanner = false;
            config.routes.before(ctx -> {
                if (!SECRET.equals(ctx.header("X-Realty-Secret"))) {
                    ctx.status(401).json(Map.of("error", "UNAUTHORIZED", "message", "nope"));
                    ctx.skipRemainingHandlers();
                }
            });
            config.routes.post("/players/names", ctx ->
                    ctx.result("{\"players\":[{\"id\":\"not-a-uuid\",\"name\":\"X\"}]}").contentType("application/json"));
            config.routes.post("/players/uuids", ctx ->
                    ctx.result("{\"players\":[{\"id\":\"not-a-uuid\",\"name\":\"X\"}]}").contentType("application/json"));
        });
    }
}
