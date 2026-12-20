package io.github.md5sha256.realty.util;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.party.PartyType;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/**
 * The one place that turns a {@link Party} into the text shown in messages, info, history and signs.
 *
 * <p>Account names are read from Treasury, which is a database read, while messages are often built
 * on the main thread. A name is therefore kept for {@link #ACCOUNT_NAME_TTL} on the injected clock.</p>
 */
public final class PartyNames {

    private static final Duration ACCOUNT_NAME_TTL = Duration.ofSeconds(60);

    private final Server server;
    private final TreasuryApi treasury;
    private final ExpiringCache<Integer, String> accountNames;

    public PartyNames(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull Clock clock) {
        this.server = server;
        this.treasury = treasury;
        this.accountNames = new ExpiringCache<>(clock, ACCOUNT_NAME_TTL);
    }

    public @NotNull String display(@NotNull Party party) {
        return switch (party) {
            case Party.Personal personal -> display(personal.playerUuid());
            case Party.Account account ->
                    accountName(account.accountId()) + " (" + PartyType.of(account.kind()).typeName() + ")";
            case Party.Group group -> group(group.groupName());
        };
    }

    public @NotNull String display(@NotNull UUID player) {
        Player online = server.getPlayer(player);
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer offline = server.getOfflinePlayer(player);
        String name = offline.getName();
        return name != null ? name : player.toString();
    }

    public static @NotNull String group(@NotNull String groupName) {
        return groupName + " (" + PartyType.GROUP.typeName() + ")";
    }

    /** An account's name in Treasury, or {@code #<id>} when Treasury no longer knows it or it has none. */
    public @NotNull String accountName(int accountId) {
        String name = accountNames.get(accountId, this::lookUp);
        return name != null && !name.isBlank() ? name : "#" + accountId;
    }

    private @Nullable String lookUp(int accountId) {
        if (treasury == null) {
            return null;
        }
        Account account = treasury.getAccountById(accountId);
        return account != null ? account.getDisplayName() : null;
    }
}
