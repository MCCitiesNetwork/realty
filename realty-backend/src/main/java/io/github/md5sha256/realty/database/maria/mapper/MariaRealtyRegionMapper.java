package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.RegionStateRow;
import io.github.md5sha256.realty.database.mapper.RealtyRegionMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * MyBatis mapper for CRUD operations on the {@code RealtyRegion} table.
 *
 * @see RealtyRegionEntity
 */
public interface MariaRealtyRegionMapper extends RealtyRegionMapper {

    @Override
    @Select("""
            INSERT INTO RealtyRegion (worldGuardRegionId, worldId)
            VALUES (#{worldGuardRegionId}, #{worldId})
            RETURNING realtyRegionId
            """)
    int registerWorldGuardRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                 @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT realtyRegionId, worldGuardRegionId, worldId
            FROM RealtyRegion
            WHERE realtyRegionId = #{realtyRegionId}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @Nullable RealtyRegionEntity selectById(@Param("realtyRegionId") int realtyRegionId);

    @Override
    @Select("""
            SELECT realtyRegionId, worldGuardRegionId, worldId
            FROM RealtyRegion
            WHERE worldGuardRegionId = #{worldGuardRegionId}
            AND worldId = #{worldId}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @Nullable RealtyRegionEntity selectByWorldGuardRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                         @Param("worldId") @NotNull UUID worldId);

    @Override
    @Delete("""
            DELETE FROM RealtyRegion
            WHERE worldGuardRegionId = #{worldGuardRegionId}
            AND worldId = #{worldId}
            """)
    int deleteByWorldGuardRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                 @Param("worldId") @NotNull UUID worldId);

    @Override
    @Delete("""
            DELETE FROM RealtyRegion
            WHERE realtyRegionId = #{realtyRegionId}
            """)
    int deleteByRealtyRegionId(@Param("realtyRegionId") int realtyRegionId);

    @Override
    @Select("""
            SELECT realtyRegionId, worldGuardRegionId, worldId
            FROM RealtyRegion
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectAll();

    @Override
    @Select("""
            SELECT realtyRegionId, worldGuardRegionId, worldId
            FROM RealtyRegion
            ORDER BY worldGuardRegionId, worldId, realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectPage(@Param("limit") int limit,
                                                 @Param("offset") int offset);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            WHERE fc.titleHolderPartyId = #{titleHolderPartyId}
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectRegionsByTitleHolder(@Param("titleHolderPartyId") int titleHolderPartyId,
                                                                 @Param("limit") int limit,
                                                                 @Param("offset") int offset);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            WHERE fc.authorityPartyId = #{authorityPartyId}
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectRegionsByAuthority(@Param("authorityPartyId") int authorityPartyId,
                                                               @Param("limit") int limit,
                                                               @Param("offset") int offset);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.landlordPartyId = #{landlordPartyId}
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectRegionsByLandlord(@Param("landlordPartyId") int landlordPartyId,
                                                              @Param("limit") int limit,
                                                              @Param("offset") int offset);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.tenantId = #{playerId}
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectRegionsByTenant(@Param("playerId") @NotNull UUID playerId,
                                                            @Param("limit") int limit,
                                                            @Param("offset") int offset);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            WHERE fc.titleHolderPartyId = #{titleHolderPartyId}
            """)
    int countRegionsByTitleHolder(@Param("titleHolderPartyId") int titleHolderPartyId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM (SELECT ap.partyId
                  FROM AccountParty ap
                  WHERE ap.accountId = #{accountId}
                  UNION ALL
                  SELECT gp.partyId
                  FROM GroupParty gp
                  INNER JOIN AccountParty ap ON ap.partyId = gp.accountPartyId
                  WHERE ap.accountId = #{accountId}) wallet
            INNER JOIN FreeholdContract fc ON fc.titleHolderPartyId = wallet.partyId
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            """)
    int countRegionsByTitleHolderAccount(@Param("accountId") int accountId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            WHERE fc.authorityPartyId = #{authorityPartyId}
            """)
    int countRegionsByAuthority(@Param("authorityPartyId") int authorityPartyId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.tenantId = #{playerId}
            """)
    int countRegionsByTenant(@Param("playerId") @NotNull UUID playerId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            INNER JOIN PersonalParty pp ON pp.partyId = fc.titleHolderPartyId
            WHERE pp.playerUuid = #{playerId}
            """)
    @NotNull List<String> selectRegionNamesByTitleHolder(@Param("playerId") @NotNull UUID playerId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.tenantId = #{playerId}
            """)
    @NotNull List<String> selectRegionNamesByTenant(@Param("playerId") @NotNull UUID playerId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.landlordPartyId = #{landlordPartyId}
            """)
    @NotNull List<String> selectRegionNamesByLandlord(@Param("landlordPartyId") int landlordPartyId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion rr
            INNER JOIN Contract c ON c.realtyRegionId = rr.realtyRegionId AND c.contractType = 'leasehold'
            INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
            WHERE lc.landlordPartyId = #{landlordPartyId}
            """)
    int countRegionsByLandlord(@Param("landlordPartyId") int landlordPartyId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion
            """)
    int countAll();

    @Override
    @Select("""
            SELECT realtyRegionId, worldGuardRegionId, worldId
            FROM RealtyRegion
            WHERE worldId = #{worldId}
            ORDER BY worldGuardRegionId, worldId, realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class)
    })
    @NotNull List<RealtyRegionEntity> selectPageByWorld(@Param("worldId") @NotNull UUID worldId,
                                                        @Param("limit") int limit,
                                                        @Param("offset") int offset);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM RealtyRegion
            WHERE worldId = #{worldId}
            """)
    int countByWorld(@Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            <script>
            SELECT DISTINCT worldGuardRegionId
            FROM RealtyRegion
            WHERE worldId = #{worldId}
              <choose>
                  <when test="candidates != null and !candidates.isEmpty()">
                      AND worldGuardRegionId IN
                      <foreach item="candidate" collection="candidates" open="(" separator="," close=")">
                          #{candidate}
                      </foreach>
                  </when>
                  <!-- An empty candidate list matches nothing. Without this the foreach emits
                       nothing at all, leaving a bare IN and a syntax error. -->
                  <otherwise>AND 1 = 0</otherwise>
              </choose>
            ORDER BY worldGuardRegionId
            </script>
            """)
    @NotNull List<String> selectRegisteredIds(@Param("worldId") @NotNull UUID worldId,
                                              @Param("candidates") @NotNull List<String> candidates);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId,
                   CASE
                       WHEN fc.freeholdContractId IS NOT NULL AND fc.titleHolderPartyId IS NOT NULL THEN 'SOLD'
                       WHEN fc.freeholdContractId IS NOT NULL THEN 'FOR_SALE'
                       WHEN lc.leaseholdContractId IS NOT NULL AND lc.tenantId IS NOT NULL THEN 'LEASED'
                       WHEN lc.leaseholdContractId IS NOT NULL THEN 'FOR_LEASE'
                   END AS state
            FROM RealtyRegion rr
            LEFT JOIN Contract cf
                   ON cf.realtyRegionId = rr.realtyRegionId AND cf.contractType = 'freehold'
            LEFT JOIN FreeholdContract fc ON fc.freeholdContractId = cf.contractId
            LEFT JOIN Contract cl
                   ON cl.realtyRegionId = rr.realtyRegionId AND cl.contractType = 'leasehold'
            LEFT JOIN LeaseholdContract lc ON lc.leaseholdContractId = cl.contractId
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "state", javaType = String.class)
    })
    @NotNull List<RegionStateRow> selectPageWithState(@Param("limit") int limit,
                                                      @Param("offset") int offset);

    @Override
    @Select("""
            SELECT rr.realtyRegionId, rr.worldGuardRegionId, rr.worldId,
                   CASE
                       WHEN fc.freeholdContractId IS NOT NULL AND fc.titleHolderPartyId IS NOT NULL THEN 'SOLD'
                       WHEN fc.freeholdContractId IS NOT NULL THEN 'FOR_SALE'
                       WHEN lc.leaseholdContractId IS NOT NULL AND lc.tenantId IS NOT NULL THEN 'LEASED'
                       WHEN lc.leaseholdContractId IS NOT NULL THEN 'FOR_LEASE'
                   END AS state
            FROM RealtyRegion rr
            LEFT JOIN Contract cf
                   ON cf.realtyRegionId = rr.realtyRegionId AND cf.contractType = 'freehold'
            LEFT JOIN FreeholdContract fc ON fc.freeholdContractId = cf.contractId
            LEFT JOIN Contract cl
                   ON cl.realtyRegionId = rr.realtyRegionId AND cl.contractType = 'leasehold'
            LEFT JOIN LeaseholdContract lc ON lc.leaseholdContractId = cl.contractId
            WHERE rr.worldId = #{worldId}
            ORDER BY rr.worldGuardRegionId, rr.worldId, rr.realtyRegionId
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "state", javaType = String.class)
    })
    @NotNull List<RegionStateRow> selectPageWithStateByWorld(@Param("worldId") @NotNull UUID worldId,
                                                             @Param("limit") int limit,
                                                             @Param("offset") int offset);

    @Override
    @Update("""
            UPDATE RealtyRegion rr
            SET rr.worldGuardRegionId = #{newWorldGuardRegionId}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND (#{requiredLandlordPartyId} IS NULL OR EXISTS (
                SELECT 1
                FROM Contract c
                INNER JOIN LeaseholdContract lc ON lc.leaseholdContractId = c.contractId
                WHERE c.realtyRegionId = rr.realtyRegionId
                AND c.contractType = 'leasehold'
                AND lc.landlordPartyId = #{requiredLandlordPartyId}))
            AND (#{requiredFreeholdParentId} IS NULL OR EXISTS (
                SELECT 1
                FROM (
                    SELECT pr.realtyRegionId
                    FROM RealtyRegion pr
                    INNER JOIN Contract pc ON pc.realtyRegionId = pr.realtyRegionId
                    WHERE pr.worldGuardRegionId = #{requiredFreeholdParentId}
                    AND pr.worldId = #{worldId}
                    AND pc.contractType = 'freehold'
                ) parent))
            """)
    int renameGuarded(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                      @Param("newWorldGuardRegionId") @NotNull String newWorldGuardRegionId,
                      @Param("worldId") @NotNull UUID worldId,
                      @Param("requiredLandlordPartyId") @Nullable Integer requiredLandlordPartyId,
                      @Param("requiredFreeholdParentId") @Nullable String requiredFreeholdParentId);
}
