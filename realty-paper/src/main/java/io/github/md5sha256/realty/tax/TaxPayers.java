package io.github.md5sha256.realty.tax;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** Whose wallet pays the property tax on a plot. */
public final class TaxPayers {

    private TaxPayers() {
    }

    /** One wallet that pays: a player, or a Treasury account together with every group mapped to it. */
    public sealed interface Payer {

        record Player(@NotNull UUID id) implements Payer {
        }

        record Account(int accountId, @NotNull AccountKind kind) implements Payer {
        }
    }

    public static @NotNull Payer of(@NotNull Party titleHolder) {
        return switch (titleHolder) {
            case Party.Personal player -> new Payer.Player(player.playerUuid());
            case Party.Account account -> new Payer.Account(account.accountId(), account.kind());
            case Party.Group group -> new Payer.Account(group.accountId(), group.accountKind());
        };
    }

    /**
     * What stops Treasury charging this payer twice in one period. A player's key must not change:
     * keys already in Treasury have this form.
     */
    public static @NotNull String dedupKey(@NotNull Payer payer, long periodMillis) {
        String who = switch (payer) {
            case Payer.Player player -> player.id().toString();
            case Payer.Account account -> "account:" + account.accountId();
        };
        return "realty:property_tax:" + who + ":" + periodMillis;
    }
}
