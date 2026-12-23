package io.github.md5sha256.realty.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * A contract party: a player, a Treasury account, or a named group backed by one.
 * The backend stores and compares parties and never calls Treasury or Vault itself.
 */
public sealed interface Party {

    record Personal(@NotNull UUID playerUuid) implements Party {}

    record Account(int accountId, @NotNull AccountKind kind) implements Party {}

    record Group(@NotNull String groupName, int accountId, @NotNull AccountKind accountKind) implements Party {

        public Group {
            groupName = groupName.toLowerCase(Locale.ROOT);
        }
    }

    /**
     * @return the party that is the player {@code playerUuid}.
     */
    static @NotNull Personal personal(@NotNull UUID playerUuid) {
        return new Personal(playerUuid);
    }

    /**
     * @return the party that is the Treasury account {@code accountId} of kind {@code kind}.
     */
    static @NotNull Account account(int accountId, @NotNull AccountKind kind) {
        return new Account(accountId, kind);
    }

    /**
     * @return the party that is the group {@code groupName}, paid through the account
     * {@code accountId}; the name is stored in lower case.
     */
    static @NotNull Group group(@NotNull String groupName, int accountId, @NotNull AccountKind accountKind) {
        return new Group(groupName, accountId, accountKind);
    }

    /**
     * @return this party's kind.
     */
    default @NotNull PartyKind partyKind() {
        return switch (this) {
            case Personal _ -> PartyKind.PERSONAL;
            case Account account -> PartyKind.of(account.kind());
            case Group _ -> PartyKind.GROUP;
        };
    }

    /**
     * @return the player UUID of {@code party} if it is a {@link Personal}.
     */
    static @NotNull Optional<UUID> playerUuidOf(@Nullable Party party) {
        return party instanceof Personal personal ? Optional.of(personal.playerUuid()) : Optional.empty();
    }

    /**
     * Whether both use the same money: the same player, or the same Treasury account, named or
     * through a group.
     */
    default boolean sharesWallet(@NotNull Party other) {
        return switch (this) {
            case Personal personal -> personal.equals(other);
            case Account account -> accountIdOf(other).equals(OptionalInt.of(account.accountId()));
            case Group group -> accountIdOf(other).equals(OptionalInt.of(group.accountId()));
        };
    }

    /**
     * @return the Treasury account {@code party} is paid through; empty for a player.
     */
    static @NotNull OptionalInt accountIdOf(@NotNull Party party) {
        return switch (party) {
            case Personal _ -> OptionalInt.empty();
            case Account account -> OptionalInt.of(account.accountId());
            case Group group -> OptionalInt.of(group.accountId());
        };
    }
}
