package io.github.md5sha256.realty.party;

import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Who works for a firm, as the Business plugin has it. Every method does I/O: never on the main thread. */
public interface FirmStaff {

    FirmStaff NONE = accountId -> new Result.Unavailable("the Business plugin is not installed");

    /** The firm that has the account, any of whose accounts identifies it. */
    @NotNull Result forAccount(int accountId);

    /** The name of the firm that has the account; empty when there is none or Business cannot be asked. */
    default @NotNull Optional<String> name(int accountId) {
        return forAccount(accountId) instanceof Result.Staff firm ? Optional.of(firm.name()) : Optional.empty();
    }

    /** The roles a firm has, as it writes them; empty when Business cannot be asked. */
    default @NotNull Optional<Set<String>> roles(int firmId) {
        return Optional.empty();
    }

    sealed interface Result {
        /**
         * @param roles the role of each current employee, the proprietor included; empty for a disbanded firm
         * @param name  the firm's name
         */
        record Staff(int firmId, boolean disbanded, @NotNull UUID proprietor, @NotNull Map<UUID, String> roles,
                     @NotNull String name) implements Result {}

        record NoFirm() implements Result {}

        record Unavailable(@NotNull String reason) implements Result {}
    }
}
