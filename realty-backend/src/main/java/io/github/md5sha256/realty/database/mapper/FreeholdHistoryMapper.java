package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.database.entity.FreeholdHistoryEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface FreeholdHistoryMapper {

    int insert(@NotNull String worldGuardRegionId,
               @NotNull UUID worldId,
               @NotNull String eventType,
               @Nullable Integer buyerPartyId,
               int authorityPartyId,
               double price);

    /**
     * As {@link #insert}, and answers with the id of the row it wrote, so that the row
     * can be removed again by {@link #deleteById} if what it records is undone.
     */
    int insertReturningId(@NotNull String worldGuardRegionId,
                          @NotNull UUID worldId,
                          @NotNull String eventType,
                          @Nullable Integer buyerPartyId,
                          int authorityPartyId,
                          double price);

    /** Removes one record. For taking back a record of something that was then undone. */
    int deleteById(int historyId);

    @Nullable Double selectLastFreeholdPrice(@NotNull String worldGuardRegionId,
                                          @NotNull UUID worldId);

    /** @return whether the title changed hands, by whatever means, in the last {@code seconds} */
    boolean titleMovedWithin(@NotNull String worldGuardRegionId, @NotNull UUID worldId, long seconds);

    @NotNull List<FreeholdHistoryEntity> searchHistory(@NotNull String worldGuardRegionId,
                                                       @NotNull UUID worldId,
                                                       @Nullable String eventType,
                                                       @Nullable LocalDateTime since,
                                                       @Nullable UUID playerId,
                                                       int limit,
                                                       int offset);

    int countHistory(@NotNull String worldGuardRegionId,
                     @NotNull UUID worldId,
                     @Nullable String eventType,
                     @Nullable LocalDateTime since,
                     @Nullable UUID playerId);

    /** Moves a renamed region's history to its new name. */
    int renameRegion(@NotNull String worldGuardRegionId, @NotNull String newWorldGuardRegionId,
                     @NotNull UUID worldId);
}
