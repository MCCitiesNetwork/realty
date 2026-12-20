package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.database.entity.SyncedPlotRow;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Base mapper interface for the {@code PlotAccess} table: the accounts and firm roles whose people
 * may build on a region. Role names match without regard to case.
 * SQL annotations are provided by database-specific sub-interfaces.
 *
 * @see PlotAccessEntity
 */
public interface PlotAccessMapper {

    /** @return the number of rows inserted: 0 means the region already has this entry */
    int insert(int realtyRegionId, int accountId, @NotNull AccountKind accountKind, @NotNull String roleName,
               @Nullable UUID addedBy);

    /** The region's entries, oldest first. */
    @NotNull List<PlotAccessEntity> selectByRegion(int realtyRegionId);

    /** Every region's entries, oldest first. */
    @NotNull List<PlotAccessEntity> selectAll();

    int delete(int realtyRegionId, int accountId, @NotNull String roleName);

    int deleteByRegion(int realtyRegionId);

    /** Every region that an account or group holds, or that has an entry or a recorded member. */
    @NotNull List<SyncedPlotRow> selectSyncedPlots();

    /** Deletes the account's entries on a region, whatever their role. */
    int deleteByAccount(int realtyRegionId, int accountId);
}
