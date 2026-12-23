package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.OfferListingRow;
import io.github.md5sha256.realty.database.entity.PlotOwnerCount;
import io.github.md5sha256.realty.database.entity.TitleHeldRegionTag;
import io.github.md5sha256.realty.database.mapper.FreeholdContractMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;


/**
 * MariaDB-specific MyBatis mapper for CRUD operations on the {@code FreeholdContract} table.
 *
 * <p>The {@code FreeholdContract} table stores the authority, title-holder, and agreed price for a
 * direct-freehold contract. Each row names its {@code RealtyRegion} and is deleted with it; the
 * {@code Contract} table (managed by {@link MariaContractMapper}) links the region to the row and
 * is written by the caller after {@link #insertFreehold}.
 *
 * @see FreeholdContractEntity
 */
public interface MariaFreeholdContractMapper extends FreeholdContractMapper {

    /**
     * {@inheritDoc}
     *
     * <p>Inserts a single row into the {@code FreeholdContract} table, naming its region so that
     * the row is deleted with the region. The {@code Contract} link row is written separately.     *
     * <p>The generated {@code freeholdContractId} is set back onto the parameter map by MyBatis via
     * {@code useGeneratedKeys}.
     */
    @Override
    @Select("""
            INSERT INTO FreeholdContract (realtyRegionId, authorityPartyId, titleHolderPartyId, price)
            VALUES (#{regionId}, #{authorityPartyId}, #{titleHolderPartyId}, #{price})
            RETURNING freeholdContractId
            """)
    int insertFreehold(@Param("regionId") int regionId,
                   @Param("price") @Nullable Double price,
                   @Param("authorityPartyId") int authorityPartyId,
                   @Param("titleHolderPartyId") @Nullable Integer titleHolderPartyId);

    @Override
    default boolean existsByRegionAndAuthority(@NotNull String worldGuardRegionId,
                                               @NotNull UUID worldId,
                                               @NotNull Party authority) {
        FreeholdContractEntity freehold = selectByRegion(worldGuardRegionId, worldId);
        return freehold != null && authority.equals(freehold.authority());
    }

    @Override
    @Select("""
            SELECT EXISTS (
                SELECT 1
                FROM FreeholdContract fc
                INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
                INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
                INNER JOIN PersonalParty pp ON pp.partyId = fc.titleHolderPartyId
                WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
                AND rr.worldId = #{worldId}
                AND pp.playerUuid = #{playerId}
            )
            """)
    boolean existsByRegionAndTitleHolder(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                         @Param("worldId") @NotNull UUID worldId,
                                         @Param("playerId") @NotNull UUID playerId);

    @Override
    @Select("""
            SELECT fc.freeholdContractId, fc.titleHolderPartyId, fc.price, fc.acceptingOffers,
            """ + PartySql.AUTHORITY_COLUMNS + """
            FROM FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            """ + PartySql.AUTHORITY_JOINS_CONTRACT + """
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    @ConstructorArgs({
            @Arg(column = "freeholdContractId", javaType = int.class),
            @Arg(resultMap = PartySql.RESULT_MAP, columnPrefix = "authority_", javaType = Party.class),
            @Arg(column = "titleHolderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "price", javaType = Double.class),
            @Arg(column = "acceptingOffers", javaType = boolean.class)
    })
    @Nullable FreeholdContractEntity selectByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                    @Param("worldId") @NotNull UUID worldId);

    @Override
    // The parties are read by a second statement rather than a join, so that the lock
    // stays on this contract's rows. Joined, FOR UPDATE would also lock the Party row,
    // which every contract of the same authority or landlord shares.
    @Select("""
            SELECT fc.freeholdContractId, fc.authorityPartyId, fc.titleHolderPartyId, fc.price, fc.acceptingOffers
            FROM FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            FOR UPDATE
            """)
    @ConstructorArgs({
            @Arg(column = "freeholdContractId", javaType = int.class),
            @Arg(column = "authorityPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "titleHolderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "price", javaType = Double.class),
            @Arg(column = "acceptingOffers", javaType = boolean.class)
    })
    @Nullable FreeholdContractEntity selectByRegionForUpdate(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                             @Param("worldId") @NotNull UUID worldId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.price = #{price}, fc.titleHolderPartyId = #{titleHolderPartyId}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int updateFreeholdByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                           @Param("worldId") @NotNull UUID worldId,
                           @Param("price") double price,
                           @Param("titleHolderPartyId") @Nullable Integer titleHolderPartyId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.price = #{price}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND (#{guardTitleHolder} = FALSE OR fc.titleHolderPartyId <=> #{requiredTitleHolderPartyId})
            AND (#{requiredAuthorityPartyId} IS NULL OR fc.authorityPartyId = #{requiredAuthorityPartyId})
            """)
    int updatePriceByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                            @Param("worldId") @NotNull UUID worldId,
                            @Param("price") @Nullable Double price,
                            @Param("guardTitleHolder") boolean guardTitleHolder,
                            @Param("requiredTitleHolderPartyId") @Nullable Integer requiredTitleHolderPartyId,
                            @Param("requiredAuthorityPartyId") @Nullable Integer requiredAuthorityPartyId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.titleHolderPartyId = #{titleHolderPartyId}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND (#{guardTitleHolder} = FALSE OR fc.titleHolderPartyId <=> #{requiredTitleHolderPartyId})
            AND (#{requiredAuthorityPartyId} IS NULL OR fc.authorityPartyId = #{requiredAuthorityPartyId})
            """)
    int updateTitleHolderByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                  @Param("worldId") @NotNull UUID worldId,
                                  @Param("titleHolderPartyId") @Nullable Integer titleHolderPartyId,
                                  @Param("guardTitleHolder") boolean guardTitleHolder,
                                  @Param("requiredTitleHolderPartyId") @Nullable Integer requiredTitleHolderPartyId,
                                  @Param("requiredAuthorityPartyId") @Nullable Integer requiredAuthorityPartyId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.titleHolderPartyId = #{buyerPartyId}, fc.price = NULL
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND fc.price IS NOT NULL
            """)
    int atomicBuy(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                  @Param("worldId") @NotNull UUID worldId,
                  @Param("buyerPartyId") int buyerPartyId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.authorityPartyId = #{authorityPartyId}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int updateAuthorityByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                @Param("worldId") @NotNull UUID worldId,
                                @Param("authorityPartyId") int authorityPartyId);

    @Override
    @Update("""
            UPDATE FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            SET fc.acceptingOffers = #{acceptingOffers}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int updateAcceptingOffersByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                      @Param("worldId") @NotNull UUID worldId,
                                      @Param("acceptingOffers") boolean acceptingOffers);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM FreeholdContract
            """)
    int countAll();

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM FreeholdContract
            WHERE titleHolderPartyId IS NOT NULL
            """)
    int countOccupied();

    @Override
    @Select("""
            SELECT COALESCE(AVG(price), 0)
            FROM FreeholdContract
            WHERE price IS NOT NULL
            """)
    double averagePrice();

    @Override
    @Select("""
            SELECT fc.titleHolderPartyId, fc.plotCount,
            """ + PartySql.TITLE_HOLDER_COLUMNS + """
            FROM (
                SELECT titleHolderPartyId, COUNT(*) AS plotCount
                FROM FreeholdContract
                WHERE titleHolderPartyId IS NOT NULL
                GROUP BY titleHolderPartyId
            ) fc
            """ + PartySql.TITLE_HOLDER_JOINS_CONTRACT + """
            """)
    @ConstructorArgs({
            @Arg(column = "titleHolderPartyId", javaType = int.class),
            @Arg(resultMap = PartySql.RESULT_MAP, columnPrefix = "titleHolder_", javaType = Party.class),
            @Arg(column = "plotCount", javaType = int.class)
    })
    @NotNull List<PlotOwnerCount> selectPlotCountsByTitleHolder();

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId, rr.worldId, fc.titleHolderPartyId, fc.price,
            """ + PartySql.AUTHORITY_COLUMNS + """
            FROM FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            """ + PartySql.AUTHORITY_JOINS_CONTRACT + """
            WHERE (fc.acceptingOffers = TRUE
                   OR EXISTS (SELECT 1 FROM FreeholdContractOffer sco
                              INNER JOIN FreeholdContractOfferPayment scop ON scop.offerId = sco.offerId
                              WHERE sco.realtyRegionId = rr.realtyRegionId))
            AND NOT EXISTS (SELECT 1 FROM FreeholdContractAuction sca
                            WHERE sca.realtyRegionId = rr.realtyRegionId AND sca.ended = FALSE)
            ORDER BY rr.worldGuardRegionId, rr.worldId
            """)
    @ConstructorArgs({
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(resultMap = PartySql.RESULT_MAP, columnPrefix = "authority_", javaType = Party.class),
            @Arg(column = "titleHolderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "price", javaType = Double.class)
    })
    @NotNull List<OfferListingRow> selectOfferListings();

    @Override
    @Select("""
            SELECT fc.titleHolderPartyId, fc.plotCount,
            """ + PartySql.TITLE_HOLDER_COLUMNS + """
            FROM (
                SELECT titleHolderPartyId, COUNT(*) AS plotCount
                FROM FreeholdContract
                WHERE titleHolderPartyId IS NOT NULL
                GROUP BY titleHolderPartyId
                ORDER BY plotCount DESC, titleHolderPartyId
                LIMIT #{limit} OFFSET #{offset}
            ) fc
            """ + PartySql.TITLE_HOLDER_JOINS_CONTRACT + """
            ORDER BY fc.plotCount DESC, fc.titleHolderPartyId
            """)
    @ConstructorArgs({
            @Arg(column = "titleHolderPartyId", javaType = int.class),
            @Arg(resultMap = PartySql.RESULT_MAP, columnPrefix = "titleHolder_", javaType = Party.class),
            @Arg(column = "plotCount", javaType = int.class)
    })
    @NotNull List<PlotOwnerCount> selectPlotCountsByTitleHolderPaged(@Param("limit") int limit,
                                                                     @Param("offset") int offset);

    @Override
    @Select("""
            SELECT COUNT(DISTINCT titleHolderPartyId)
            FROM FreeholdContract
            WHERE titleHolderPartyId IS NOT NULL
            """)
    int countDistinctTitleHolders();

    @Override
    @Select("""
            SELECT fc.titleHolderPartyId, rr.worldId, rr.worldGuardRegionId, rt.tagId,
            """ + PartySql.TITLE_HOLDER_COLUMNS + """
            FROM FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = c.realtyRegionId
            LEFT JOIN RegionTag rt ON rt.worldGuardRegionId = rr.worldGuardRegionId
                AND rt.worldId = rr.worldId
            """ + PartySql.TITLE_HOLDER_JOINS_CONTRACT + """
            WHERE fc.titleHolderPartyId IS NOT NULL
            """)
    @ConstructorArgs({
            @Arg(column = "titleHolderPartyId", javaType = int.class),
            @Arg(resultMap = PartySql.RESULT_MAP, columnPrefix = "titleHolder_", javaType = Party.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "tagId", javaType = String.class)
    })
    @NotNull List<TitleHeldRegionTag> selectTitleHeldRegionTags();

    @Override
    @Select("""
            SELECT fc.freeholdContractId
            FROM FreeholdContract fc
            WHERE fc.authorityPartyId = #{authorityPartyId}
            ORDER BY fc.freeholdContractId
            FOR UPDATE
            """)
    @NotNull List<Integer> lockByAuthority(@Param("authorityPartyId") int authorityPartyId);

    @Override
    @Select("""
            SELECT c.realtyRegionId
            FROM FreeholdContract fc
            INNER JOIN Contract c ON c.contractId = fc.freeholdContractId AND c.contractType = 'freehold'
            WHERE fc.authorityPartyId = #{authorityPartyId}
            AND (
                EXISTS (SELECT 1 FROM FreeholdContractAuction a
                        WHERE a.realtyRegionId = c.realtyRegionId AND a.ended = FALSE)
                OR (EXISTS (SELECT 1 FROM FreeholdContractOffer o
                            WHERE o.realtyRegionId = c.realtyRegionId)
                    AND NOT EXISTS (SELECT 1 FROM FreeholdContractOfferPayment op
                                    WHERE op.realtyRegionId = c.realtyRegionId))
            )
            ORDER BY c.realtyRegionId
            """)
    @NotNull List<Integer> selectOpenSaleRegionIdsByAuthority(@Param("authorityPartyId") int authorityPartyId);

}
