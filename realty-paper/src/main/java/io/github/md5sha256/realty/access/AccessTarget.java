package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.party.PartyRefusal;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** Who {@code /realty add} and {@code /realty remove} act on. */
public sealed interface AccessTarget {

    /** A WorldGuard member. */
    record Player(@NotNull UUID id, @NotNull String name) implements AccessTarget {}

    /** A permission group, which WorldGuard keeps as a member group. It needs no account. */
    record Group(@NotNull String name) implements AccessTarget {}

    /**
     * A stored entry: an account's people, or a firm's employees in one role.
     *
     * @param role  the role as the firm writes it, or {@code ""} for everyone
     * @param shown the firm's or account's name
     */
    record Entry(@NotNull Party.Account account, @NotNull String role, @NotNull String shown)
            implements AccessTarget {}

    /** The name was not accepted. */
    record Refused(@NotNull PartyRefusal refusal) implements AccessTarget {}
}
