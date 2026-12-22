package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.party.FirmStaff;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyType;
import org.jetbrains.annotations.NotNull;

import java.util.function.IntFunction;

/**
 * Writes an access entry as a sender types it, such as {@code bus:Acme/Architect}, so that the text
 * can be copied into {@code /realty remove}. Asks Business, so use it on the database executor.
 */
public final class AccessNames {

    private final FirmStaff staff;
    private final IntFunction<String> accountNames;

    /** @param accountNames an account's name in Treasury, or {@code #<id>} for one without a name */
    public AccessNames(@NotNull FirmStaff staff, @NotNull IntFunction<String> accountNames) {
        this.staff = staff;
        this.accountNames = accountNames;
    }

    public @NotNull String typed(@NotNull PlotAccessEntity entry) {
        return typed(Party.account(entry.accountId(), entry.accountKind()), entry.roleName());
    }

    /** A firm's own name or an account's name, or {@code #<id>} when neither is known. */
    public @NotNull String plainName(@NotNull Party.Account account) {
        return account.kind() == AccountKind.BUSINESS
                && this.staff.forAccount(account.accountId()) instanceof FirmStaff.Result.Staff firm ? firm.name()
                : this.accountNames.apply(account.accountId());
    }

    private @NotNull String typed(@NotNull Party.Account account, @NotNull String role) {
        return new PlotAccessName(name(account), role).typed();
    }

    private @NotNull PartyName name(@NotNull Party.Account account) {
        // A firm is named by its own name, as its account's name would find nothing.
        String name = account.kind() == AccountKind.BUSINESS
                ? this.staff.forAccount(account.accountId()) instanceof FirmStaff.Result.Staff firm ? firm.name() : "#"
                : this.accountNames.apply(account.accountId());
        PartyType type = PartyType.of(account.kind());
        return name.startsWith("#") ? new PartyName.TypedId(type, account.accountId())
                : new PartyName.Typed(type, name);
    }

    /** The same for who a command acted on. */
    public @NotNull String typed(@NotNull AccessTarget target) {
        return switch (target) {
            case AccessTarget.Player player -> player.name();
            case AccessTarget.Group group -> PartyType.GROUP.typed(group.name());
            case AccessTarget.Entry entry -> typed(entry.account(), entry.role());
            case AccessTarget.Refused refused -> refused.refusal().name();
        };
    }
}
