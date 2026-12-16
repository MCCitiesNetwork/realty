package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The kind of party a name is, and the prefix that names it, such as {@code gov:Interior}. A name
 * without a prefix is looked up as every type a command accepts.
 */
public enum PartyType {
    PLAYER("plr", "player", null),
    GOVERNMENT("gov", "government", AccountKind.GOVERNMENT),
    BUSINESS("bus", "business", AccountKind.BUSINESS),
    SYSTEM("sys", "system", AccountKind.SYSTEM),
    GROUP("grp", "group", null);

    public static final Set<PartyType> ALL = Collections.unmodifiableSet(EnumSet.allOf(PartyType.class));
    public static final Set<PartyType> ACCOUNTS =
            Collections.unmodifiableSet(EnumSet.of(GOVERNMENT, BUSINESS, SYSTEM));
    public static final Set<PartyType> PLAYERS = Collections.unmodifiableSet(EnumSet.of(PLAYER));

    private final String prefix;
    private final String typeName;
    private final @Nullable AccountKind accountKind;

    PartyType(@NotNull String prefix, @NotNull String typeName, @Nullable AccountKind accountKind) {
        this.prefix = prefix;
        this.typeName = typeName;
        this.accountKind = accountKind;
    }

    /** As messages and settings.yml name the type: {@code government}. */
    public @NotNull String typeName() {
        return typeName;
    }

    /** The account kind; empty for a player or a group, which is not named by an account id. */
    public @NotNull Optional<AccountKind> accountKind() {
        return Optional.ofNullable(accountKind);
    }

    /** Matched without regard to case; empty if no type has this prefix. */
    public static @NotNull Optional<PartyType> byPrefix(@NotNull String prefix) {
        return Arrays.stream(values()).filter(type -> type.prefix.equalsIgnoreCase(prefix)).findFirst();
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
