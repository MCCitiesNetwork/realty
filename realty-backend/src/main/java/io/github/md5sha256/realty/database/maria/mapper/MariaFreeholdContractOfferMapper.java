package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferEntity;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.database.mapper.FreeholdContractOfferMapper;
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
 * MariaDB-specific MyBatis mapper for query operations on the {@code FreeholdContractOffer} table.
 *
 * @see FreeholdContractOfferEntity
 */
public interface MariaFreeholdContractOfferMapper extends FreeholdContractOfferMapper {

    @Override
    @Select("""
            SELECT sco.offerId, sco.realtyRegionId, sco.offererPartyId, sco.placedBy, sco.offerPrice, sco.offerTime
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    @ConstructorArgs({
            @Arg(column = "offerId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "offerTime", javaType = LocalDateTime.class)
    })
    @Nullable List<FreeholdContractOfferEntity> selectByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                           @Param("worldId") @NotNull UUID worldId);

    @Override
    // IGNORE, because a player has one offer on a region at most. If they have made a new
    // one since theirs was withdrawn, the new one stands and this does nothing. Failing
    // here would fail the rollback it is part of, and leave a buyer who did not pay
    // holding the title.
    @Insert("""
            INSERT IGNORE INTO FreeholdContractOffer (realtyRegionId, offererPartyId, placedBy, offerPrice, offerTime)
            SELECT rr.realtyRegionId, #{offererPartyId}, #{placedBy}, #{offerPrice}, #{offerTime}
            FROM RealtyRegion rr
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int restoreOffer(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                     @Param("worldId") @NotNull UUID worldId,
                     @Param("offererPartyId") int offererPartyId,
                     @Param("placedBy") @NotNull UUID placedBy,
                     @Param("offerPrice") double offerPrice,
                     @Param("offerTime") @NotNull LocalDateTime offerTime);

    @Override
    @Insert("""
            INSERT INTO FreeholdContractOffer (realtyRegionId, offererPartyId, placedBy, offerPrice)
            SELECT rr.realtyRegionId, #{offererPartyId}, #{placedBy}, #{offerPrice}
            FROM RealtyRegion rr
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int insertOffer(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                    @Param("worldId") @NotNull UUID worldId,
                    @Param("offererPartyId") int offererPartyId,
                    @Param("placedBy") @NotNull UUID placedBy,
                    @Param("offerPrice") double offerPrice);

    @Override
    @Delete("""
            DELETE sco
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int deleteOffers(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                     @Param("worldId") @NotNull UUID worldId);

    @Override
    @Delete("""
            DELETE sco
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sco.offererPartyId = #{offererPartyId}
            """)
    int deleteOfferByOfferer(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                             @Param("worldId") @NotNull UUID worldId,
                             @Param("offererPartyId") int offererPartyId);

    @Override
    @Delete("""
            DELETE sco
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sco.offererPartyId != #{excludedOffererPartyId}
            """)
    int deleteOtherOffers(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                          @Param("worldId") @NotNull UUID worldId,
                          @Param("excludedOffererPartyId") int excludedOffererPartyId);

    @Override
    @Select("""
            SELECT COUNT(*) > 0
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    boolean existsByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                           @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT COUNT(*) > 0
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sco.offererPartyId = #{offererPartyId}
            """)
    boolean existsByOfferer(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                            @Param("worldId") @NotNull UUID worldId,
                            @Param("offererPartyId") int offererPartyId);

    @Override
    @Select("""
            SELECT sco.offerId, sco.realtyRegionId, sco.offererPartyId, sco.placedBy, sco.offerPrice, sco.offerTime
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sco.offererPartyId = #{offererPartyId}
            """)
    @ConstructorArgs({
            @Arg(column = "offerId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "offerTime", javaType = LocalDateTime.class)
    })
    @Nullable FreeholdContractOfferEntity selectByOfferer(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                      @Param("worldId") @NotNull UUID worldId,
                                                      @Param("offererPartyId") int offererPartyId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId, rr.worldId, sco.offererPartyId, sco.offerPrice, sco.offerTime,
                   scop.currentPayment, scop.paymentDeadline
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            LEFT JOIN FreeholdContractOfferPayment scop ON scop.offerId = sco.offerId
            WHERE sco.offererPartyId = #{offererPartyId}
            ORDER BY sco.offerTime DESC
            """)
    @ConstructorArgs({
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "offerTime", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = Double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class)
    })
    @NotNull List<OutboundOfferView> selectAllByOfferer(@Param("offererPartyId") int offererPartyId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId, rr.worldId, fc.titleHolderPartyId, sco.offererPartyId, sco.placedBy,
                   sco.offerPrice, sco.offerTime,
                   scop.currentPayment, scop.paymentDeadline
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            INNER JOIN Contract c ON c.realtyRegionId = sco.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            LEFT JOIN FreeholdContractOfferPayment scop ON scop.offerId = sco.offerId
            WHERE fc.titleHolderPartyId = #{titleHolderPartyId}
            ORDER BY sco.offerTime DESC
            """)
    @ConstructorArgs({
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "titleHolderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "offerTime", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = Double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class)
    })
    @NotNull List<InboundOfferView> selectAllByTitleHolder(@Param("titleHolderPartyId") int titleHolderPartyId);

    @Override
    @Select("""
            SELECT rr.worldGuardRegionId, rr.worldId, fc.titleHolderPartyId, sco.offererPartyId, sco.placedBy,
                   sco.offerPrice, sco.offerTime,
                   scop.currentPayment, scop.paymentDeadline
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            INNER JOIN Contract c ON c.realtyRegionId = sco.realtyRegionId AND c.contractType = 'freehold'
            INNER JOIN FreeholdContract fc ON fc.freeholdContractId = c.contractId
            LEFT JOIN FreeholdContractOfferPayment scop ON scop.offerId = sco.offerId
            ORDER BY sco.offerTime
            """)
    @ConstructorArgs({
            @Arg(column = "worldGuardRegionId", javaType = String.class),
            @Arg(column = "worldId", javaType = UUID.class),
            @Arg(column = "titleHolderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "offerTime", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = Double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class)
    })
    @NotNull List<InboundOfferView> selectAllOpen();

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM FreeholdContractOffer
            """)
    int countAll();

}
