package io.github.md5sha256.realty.rest;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.rest.json.PartyRef;
import io.github.md5sha256.realty.rest.json.RegionMembersResponse;
import io.github.md5sha256.realty.rest.module.ModuleClient;
import io.github.md5sha256.realty.rest.module.ModuleResult;
import io.github.md5sha256.realty.rest.module.PartyNames;
import io.github.md5sha256.realty.rest.module.RegionMembers;
import io.javalin.http.Context;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * {@code GET /v1/region/members?world=&region=} -- the region's WorldGuard owner and member
 * lists.
 *
 * <p>The region must be one Realty manages: WorldGuard knows regions this API does not speak
 * for, and an unregistered id is a 404 here rather than a pass-through to WorldGuard.</p>
 *
 * <p>There is no login here, so nobody is shown for working for an account: see
 * {@link RegionMembersResponse}.</p>
 *
 * <p>The lists are module-sourced, so unlike the enrichment paths there is nothing to degrade to and
 * an unreachable module is a 502.</p>
 */
final class RegionMembersHandler {

    /**
     * How long after a title moves nobody is named. WorldGuard follows within a tick or two of the
     * payment, so a minute leaves room for a slow one.
     */
    private static final Duration TITLE_SETTLES = Duration.ofMinutes(1);

    private final RealtyBackend backend;
    private final Database database;
    private final WorldLookup worldLookup;
    private final ModuleClient moduleClient;

    RegionMembersHandler(@NotNull RealtyBackend backend,
                         @NotNull Database database,
                         @NotNull WorldLookup worldLookup,
                         @NotNull ModuleClient moduleClient) {
        this.backend = backend;
        this.database = database;
        this.worldLookup = worldLookup;
        this.moduleClient = moduleClient;
    }

    void handle(@NotNull Context ctx) {
        UUID worldId = this.worldLookup.resolve(QueryParams.required(ctx, "world"));
        String regionId = QueryParams.required(ctx, "region");
        requireRegistered(worldId, regionId);

        // A title or an entry changes in the database before WorldGuard follows, or the other way
        // round. So the database is asked before and after, and what either answer hides is hidden.
        PlotAccessState before = this.backend.plotAccess(regionId, worldId);
        RegionMembers members = switch (this.moduleClient.members(worldId, regionId)) {
            case ModuleResult.Found<RegionMembers> result -> result.value();
            case ModuleResult.NotFound<RegionMembers> notFound -> throw ApiException.notFound(
                    "REGION_NOT_FOUND",
                    "Realty knows that region, but WorldGuard no longer does");
            case ModuleResult.Unavailable<RegionMembers> unavailable -> throw ApiException.badGateway(
                    "MEMBERS_UNAVAILABLE",
                    "Reading region members requires the query-service module, which is not reachable");
        };

        PlotAccessState access = this.backend.plotAccess(regionId, worldId);
        // Whoever is left out here is left out of the name lookup too.
        boolean behind = isBehind(before, members) || isBehind(access, members)
                || this.backend.titleMovedWithin(regionId, worldId, TITLE_SETTLES);
        boolean accountHeld = before.titleHolder() instanceof Party.Account
                || access.titleHolder() instanceof Party.Account;
        List<UUID> owners = behind || accountHeld ? List.of() : members.owners().playerIds();
        List<UUID> others = behind ? List.of() : members.members().playerIds().stream()
                .filter(id -> !before.recorded().contains(id) && !access.recorded().contains(id))
                .toList();
        List<Party> named = new ArrayList<>();
        owners.forEach(id -> named.add(Party.personal(id)));
        others.forEach(id -> named.add(Party.personal(id)));
        Set<Integer> firms = new LinkedHashSet<>();
        for (PlotAccessEntity entry : access.entries()) {
            if (entry.accountKind() == AccountKind.BUSINESS) {
                firms.add(entry.accountId());
            } else {
                named.add(Party.account(entry.accountId(), entry.accountKind()));
            }
        }
        PartyNames.Resolved names = PartyNames.resolve(this.moduleClient, named);
        Map<Integer, String> firmNames = firms.isEmpty() ? Map.of() : this.moduleClient.firmNames(firms);
        ctx.json(new RegionMembersResponse(
                party(members.owners(), owners, names),
                party(members.members(), others, names),
                access.entries().stream().map(entry -> typed(entry, names, firmNames)).toList()));
    }

    /**
     * Whether WorldGuard has not yet followed the title to the player who holds it. Its lists are
     * then still the last holder's, whose people may be a firm's staff. This holds however long
     * WorldGuard takes, for instance when the server stopped in between; {@link #TITLE_SETTLES}
     * covers what it cannot see, such as a title that passes to one of the firm's own people.
     */
    private static boolean isBehind(@NotNull PlotAccessState access, @NotNull RegionMembers members) {
        return access.titleHolder() instanceof Party.Personal holder
                && !members.owners().playerIds().contains(holder.playerUuid());
    }

    /** An entry as a player types it in game: {@code bus:Acme/Architect}, or {@code bus:#7} without a name. */
    private static @NotNull String typed(@NotNull PlotAccessEntity entry, @NotNull PartyNames.Resolved names,
                                         @NotNull Map<Integer, String> firmNames) {
        String name = entry.accountKind() == AccountKind.BUSINESS ? firmNames.get(entry.accountId())
                : Objects.requireNonNull(names.ref(Party.account(entry.accountId(), entry.accountKind()))).name();
        String prefix = switch (entry.accountKind()) {
            case BUSINESS -> "bus:";
            case GOVERNMENT -> "gov:";
            case SYSTEM -> "sys:";
        };
        String role = entry.roleName().isEmpty() ? "" : "/" + entry.roleName();
        if (name == null || name.isBlank()) {
            return prefix + "#" + entry.accountId() + role;
        }
        // As the plugin's PartyName quotes it: a space would end the argument, and so on.
        String text = name + role;
        boolean plain = text.chars().noneMatch(c -> Character.isWhitespace(c) || c == ':') && !text.startsWith("#");
        return prefix + (plain ? text : "\"" + text + "\"");
    }

    private void requireRegistered(@NotNull UUID worldId, @NotNull String regionId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            if (session.realtyRegionMapper().selectByWorldGuardRegion(regionId, worldId) == null) {
                throw ApiException.notFound("REGION_NOT_FOUND",
                        "No region is registered under that id in that world");
            }
        }
    }

    private static @NotNull RegionMembersResponse.Party party(@NotNull RegionMembers.Party party,
                                                              @NotNull List<UUID> shown,
                                                              @NotNull PartyNames.Resolved names) {
        List<PartyRef> players = new ArrayList<>(shown.size());
        for (UUID id : shown) {
            players.add(Objects.requireNonNull(names.ref(id)));
        }
        return new RegionMembersResponse.Party(players, party.playerNames(), party.groups());
    }
}
