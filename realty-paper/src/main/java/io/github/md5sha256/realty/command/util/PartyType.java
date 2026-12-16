package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The kind of party a name is, and the prefix that names it, such as {@code gov:Interior}. A name
 * without a prefix is looked up as every type a command accepts.
 */
public enum PartyType {
    PLAYER("plr", null),
    GOVERNMENT("gov", AccountKind.GOVERNMENT),
    BUSINESS("bus", AccountKind.BUSINESS),
    SYSTEM("sys", AccountKind.SYSTEM),
    GROUP("grp", null);

    public static final Set<PartyType> ALL = Collections.unmodifiableSet(EnumSet.allOf(PartyType.class));
    public static final Set<PartyType> ACCOUNTS =
            Collections.unmodifiableSet(EnumSet.of(GOVERNMENT, BUSINESS, SYSTEM));
    public static final Set<PartyType> PLAYERS = Collections.unmodifiableSet(EnumSet.of(PLAYER));

    private final String prefix;
    private final AccountKind accountKind;

    PartyType(@NotNull String prefix, @Nullable AccountKind accountKind) {
        this.prefix = prefix;
        this.accountKind = accountKind;
    }

    /** Lower case, as messages and settings.yml name the type: {@code government}. */
    public @NotNull String typeName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The account kind, or {@code null} for a player or a group. */
    /** Whether a party of this type is found through Treasury: every type but a player. */
    public boolean needsTreasury() {
        return this != PLAYER;
    }

    public @Nullable AccountKind accountKind() {
        return accountKind;
    }

    /** Matched without regard to case; {@code null} if no type has this prefix. */
    public static @Nullable PartyType byPrefix(@NotNull String prefix) {
        for (PartyType type : values()) {
            if (type.prefix.equalsIgnoreCase(prefix)) {
                return type;
            }
        }
        return null;
    }

    public static @NotNull PartyType of(@NotNull AccountKind kind) {
        return switch (kind) {
            case GOVERNMENT -> GOVERNMENT;
            case BUSINESS -> BUSINESS;
            case SYSTEM -> SYSTEM;
        };
    }

    /** What a sender types to name {@code name} as this type, such as {@code bus:"Acme Inc."}. */
    public @NotNull String typed(@NotNull String name) {
        return label() + PartyName.quoteIfNeeded(name);
    }

    /** What a sender types to name an account of this type by its id, such as {@code gov:#12}. */
    public @NotNull String typedId(int accountId) {
        return label() + "#" + accountId;
    }

    /** The prefixes of {@code types}, in declaration order, as a message lists them: {@code gov:, bus:}. */
    public static @NotNull String prefixes(@NotNull Set<PartyType> types) {
        return Arrays.stream(values())
                .filter(types::contains)
                .map(PartyType::label)
                .collect(Collectors.joining(", "));
    }

    private @NotNull String label() {
        return prefix + ":";
    }
}
