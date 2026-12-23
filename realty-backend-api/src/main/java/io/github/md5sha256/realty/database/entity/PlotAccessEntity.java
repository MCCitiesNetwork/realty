package io.github.md5sha256.realty.database.entity;

import io.github.md5sha256.realty.api.AccountKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One entry in the list of who may build on a plot: the people of an account, or of one role in a firm.
 *
 * @param roleName the firm's role, or {@code ""} for everyone on the account
 * @param addedBy  who added the entry, or {@code null} for the console
 */
public record PlotAccessEntity(int plotAccessId, int realtyRegionId, int accountId, @NotNull AccountKind accountKind,
                               @NotNull String roleName, @Nullable UUID addedBy, @NotNull LocalDateTime addedAt) {
}
