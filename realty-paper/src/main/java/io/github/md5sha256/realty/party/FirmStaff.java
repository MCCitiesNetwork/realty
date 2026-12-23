package io.github.md5sha256.realty.party;

import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

public interface FirmStaff {
    FirmStaff NONE = accountId -> new Result.Unavailable("the Business plugin is not installed");
    @NotNull Result forAccount(int accountId);          // does I/O: never on the main thread

    sealed interface Result {
        record Staff(int firmId, boolean disbanded, @NotNull UUID proprietor,
                     @NotNull Map<UUID, String> roles) implements Result {}
        record NoFirm() implements Result {}
        record Unavailable(@NotNull String reason) implements Result {}
    }
}
