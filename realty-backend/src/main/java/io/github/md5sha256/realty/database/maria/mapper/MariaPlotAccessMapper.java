package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.database.entity.SyncedPlotRow;
import io.github.md5sha256.realty.database.mapper.PlotAccessMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * MariaDB-specific MyBatis mapper for the {@code PlotAccess} table.
 */
public interface MariaPlotAccessMapper extends PlotAccessMapper {

    // A no-op update rather than INSERT IGNORE, which would also hide a value that does not fit. The
    // NOT EXISTS gives the count its meaning: the driver counts a matched duplicate as a row.
    @Override
    @Insert("""
            INSERT INTO PlotAccess (realtyRegionId, accountId, accountKind, roleName, addedBy)
            SELECT #{realtyRegionId}, #{accountId}, #{accountKind}, #{roleName}, #{addedBy}
            FROM DUAL
            WHERE NOT EXISTS (
                SELECT 1
                FROM PlotAccess
                WHERE realtyRegionId = #{realtyRegionId}
                AND accountId = #{accountId}
                AND roleName = #{roleName}
            )
            ON DUPLICATE KEY UPDATE plotAccessId = plotAccessId
            """)
    int insert(@Param("realtyRegionId") int realtyRegionId, @Param("accountId") int accountId,
               @Param("accountKind") @NotNull AccountKind accountKind, @Param("roleName") @NotNull String roleName,
               @Param("addedBy") @Nullable UUID addedBy);

    @Override
    @Select("""
            SELECT plotAccessId, realtyRegionId, accountId, accountKind, roleName, addedBy, addedAt
            FROM PlotAccess
            WHERE realtyRegionId = #{realtyRegionId}
            ORDER BY plotAccessId
            """)
    @ConstructorArgs({
            @Arg(column = "plotAccessId", javaType = int.class, id = true),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "accountId", javaType = int.class),
            @Arg(column = "accountKind", javaType = AccountKind.class),
            @Arg(column = "roleName", javaType = String.class),
            @Arg(column = "addedBy", javaType = UUID.class),
            @Arg(column = "addedAt", javaType = LocalDateTime.class)
    })
    @NotNull List<PlotAccessEntity> selectByRegion(@Param("realtyRegionId") int realtyRegionId);

    @Override
    @Select("""
            SELECT plotAccessId, realtyRegionId, accountId, accountKind, roleName, addedBy, addedAt
            FROM PlotAccess
            ORDER BY plotAccessId
            """)
    @ConstructorArgs({
            @Arg(column = "plotAccessId", javaType = int.class, id = true),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "accountId", javaType = int.class),
            @Arg(column = "accountKind", javaType = AccountKind.class),
            @Arg(column = "roleName", javaType = String.class),
            @Arg(column = "addedBy", javaType = UUID.class),
            @Arg(column = "addedAt", javaType = LocalDateTime.class)
    })
    @NotNull List<PlotAccessEntity> selectAll();

    @Override
    @Delete("""
            DELETE FROM PlotAccess
            WHERE realtyRegionId = #{realtyRegionId}
            AND accountId = #{accountId}
            AND roleName = #{roleName}
            """)
    int delete(@Param("realtyRegionId") int realtyRegionId, @Param("accountId") int accountId,
               @Param("roleName") @NotNull String roleName);

    @Override
    @Delete("""
            DELETE FROM PlotAccess
            WHERE realtyRegionId = #{realtyRegionId}
            """)
    int deleteByRegion(@Param("realtyRegionId") int realtyRegionId);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId, fc.titleHolderPartyId
            FROM RealtyRegion rr
            LEFT JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            LEFT JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            LEFT JOIN Party p ON p.partyId = fc.titleHolderPartyId
            WHERE p.kind <> 'PERSONAL'
            OR EXISTS (SELECT 1 FROM PlotAccess pa WHERE pa.realtyRegionId = rr.realtyRegionId)
            OR EXISTS (SELECT 1 FROM PlotAccessMember pm WHERE pm.realtyRegionId = rr.realtyRegionId)
            ORDER BY rr.realtyRegionId
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class, id = true),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "titleHolderPartyId", javaType = Integer.class)
    })
    @NotNull List<SyncedPlotRow> selectSyncedPlots();

    @Override
    @Delete("""
            DELETE FROM PlotAccess
            WHERE realtyRegionId = #{realtyRegionId}
            AND accountId = #{accountId}
            """)
    int deleteByAccount(@Param("realtyRegionId") int realtyRegionId, @Param("accountId") int accountId);
}
