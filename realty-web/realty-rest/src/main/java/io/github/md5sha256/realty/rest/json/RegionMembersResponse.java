package io.github.md5sha256.realty.rest.json;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * A region's WorldGuard owner and member lists.
 *
 * <p>Each domain keeps WorldGuard's three kinds of entry apart. {@code players} are the UUID
 * entries, named where the module could name them; {@code playerNames} are legacy name entries,
 * which carry no id at all and so cannot be a {@link PartyRef}; {@code groups} are permission
 * groups, which are not players. Flattening them would report a legacy-configured region as
 * having no owners.</p>
 *
 * <p>This is served without a login, so the people of an account are left out: the owners' players
 * when an account holds the title, and the members let in through an entry. {@code access} lists the
 * entries themselves, as a player types them, such as {@code bus:Acme/Architect}.</p>
 */
public record RegionMembersResponse(@NotNull Party owners, @NotNull Party members, @NotNull List<String> access) {

    public record Party(@NotNull List<PartyRef> players,
                        @NotNull List<String> playerNames,
                        @NotNull List<String> groups) {
    }
}
