package io.github.md5sha256.realty.settings;

import io.github.md5sha256.realty.api.AccountKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * Which kinds of account pay no property tax. A kind the file does not name has its default:
 * businesses pay, governments and system accounts do not.
 */
@ConfigSerializable
public record ExemptAccountTypes(
        @Setting("business") @Nullable Boolean business,
        @Setting("government") @Nullable Boolean government,
        @Setting("system") @Nullable Boolean system
) {

    public ExemptAccountTypes {
        business = business != null && business;
        government = government == null || government;
        system = system == null || system;
    }

    public boolean includes(@NotNull AccountKind kind) {
        return switch (kind) {
            case BUSINESS -> business;
            case GOVERNMENT -> government;
            case SYSTEM -> system;
        };
    }
}
