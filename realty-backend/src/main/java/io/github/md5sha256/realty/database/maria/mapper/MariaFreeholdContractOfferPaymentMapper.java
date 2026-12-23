package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferPaymentEntity;
import io.github.md5sha256.realty.database.mapper.FreeholdContractOfferPaymentMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * MariaDB-specific MyBatis mapper for query operations on the {@code FreeholdContractOfferPayment} table.
 *
 * @see FreeholdContractOfferPaymentEntity
 */
public interface MariaFreeholdContractOfferPaymentMapper extends FreeholdContractOfferPaymentMapper {

    @Override
    @Select("""
            SELECT scop.offerId, scop.realtyRegionId, scop.offererPartyId, scop.placedBy, scop.offerPrice,
                   scop.paymentDeadline, scop.currentPayment, scop.totalDue, scop.oldRules, scop.acceptedBy,
                   scop.pendingPayment, scop.pendingSince
            FROM FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    @Results(id = "offerPaymentRow")
    @ConstructorArgs({
            @Arg(column = "offerId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = double.class),
            @Arg(column = "totalDue", javaType = double.class),
            @Arg(column = "oldRules", javaType = boolean.class),
            @Arg(column = "acceptedBy", javaType = UUID.class),
            @Arg(column = "pendingPayment", javaType = double.class),
            @Arg(column = "pendingSince", javaType = LocalDateTime.class)
    })
    @Nullable FreeholdContractOfferPaymentEntity selectByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                             @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT scop.offerId, scop.realtyRegionId, scop.offererPartyId, scop.placedBy, scop.offerPrice,
                   scop.paymentDeadline, scop.currentPayment, scop.totalDue, scop.oldRules, scop.acceptedBy,
                   scop.pendingPayment, scop.pendingSince
            FROM FreeholdContractOfferPayment scop
            WHERE scop.paymentDeadline < NOW()
            """)
    @ConstructorArgs({
            @Arg(column = "offerId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "offererPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "offerPrice", javaType = double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = double.class),
            @Arg(column = "totalDue", javaType = double.class),
            @Arg(column = "oldRules", javaType = boolean.class),
            @Arg(column = "acceptedBy", javaType = UUID.class),
            @Arg(column = "pendingPayment", javaType = double.class),
            @Arg(column = "pendingSince", javaType = LocalDateTime.class)
    })
    @NotNull List<FreeholdContractOfferPaymentEntity> selectAllExpired();

    @Override
    @Select("""
            SELECT scop.offerId, scop.realtyRegionId, scop.offererPartyId, scop.placedBy, scop.offerPrice,
                   scop.paymentDeadline, scop.currentPayment, scop.totalDue, scop.oldRules, scop.acceptedBy,
                   scop.pendingPayment, scop.pendingSince
            FROM FreeholdContractOfferPayment scop
            WHERE scop.offerId = #{offerId}
            AND scop.paymentDeadline < NOW()
            """)
    @ResultMap("offerPaymentRow")
    @Nullable FreeholdContractOfferPaymentEntity selectExpiredById(@Param("offerId") int offerId);

    @Override
    @Select("""
            SELECT scop.offerId, scop.realtyRegionId, scop.offererPartyId, scop.placedBy, scop.offerPrice,
                   scop.paymentDeadline, scop.currentPayment, scop.totalDue, scop.oldRules, scop.acceptedBy,
                   scop.pendingPayment, scop.pendingSince
            FROM FreeholdContractOfferPayment scop
            WHERE ROUND(scop.currentPayment, 2) >= ROUND(scop.totalDue, 2)
            AND scop.pendingPayment = 0
            ORDER BY scop.offerId
            """)
    @ResultMap("offerPaymentRow")
    @NotNull List<FreeholdContractOfferPaymentEntity> selectFullyPaidUnfinalized();

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment
            SET pendingPayment = #{amount}, pendingSince = NOW()
            WHERE offerId = #{offerId}
            AND pendingPayment = 0
            AND currentPayment = #{expectedCurrent}
            """)
    int recordPending(@Param("offerId") int offerId, @Param("expectedCurrent") double expectedCurrent,
                      @Param("amount") double amount);

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            SET scop.currentPayment = scop.currentPayment + scop.pendingPayment,
                scop.pendingPayment = 0,
                scop.pendingSince = NULL
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scop.offererPartyId = #{offererPartyId}
            AND scop.pendingPayment > 0
            AND ABS(scop.pendingPayment - #{amount}) < 0.005
            """)
    int confirmPending(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                       @Param("worldId") @NotNull UUID worldId,
                       @Param("offererPartyId") int offererPartyId,
                       @Param("amount") double amount);

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            SET scop.pendingPayment = 0,
                scop.pendingSince = NULL
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scop.offererPartyId = #{offererPartyId}
            AND scop.pendingPayment > 0
            AND ABS(scop.pendingPayment - #{amount}) < 0.005
            """)
    int clearPending(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                     @Param("worldId") @NotNull UUID worldId,
                     @Param("offererPartyId") int offererPartyId,
                     @Param("amount") double amount);

    @Override
    @Select("""
            SELECT scop.offerId, scop.realtyRegionId, scop.offererPartyId, scop.placedBy, scop.offerPrice,
                   scop.paymentDeadline, scop.currentPayment, scop.totalDue, scop.oldRules, scop.acceptedBy,
                   scop.pendingPayment, scop.pendingSince
            FROM FreeholdContractOfferPayment scop
            WHERE scop.pendingPayment > 0
            AND scop.pendingSince < NOW() - INTERVAL #{minutes} MINUTE
            ORDER BY scop.offerId
            """)
    @ResultMap("offerPaymentRow")
    @NotNull List<FreeholdContractOfferPaymentEntity> selectStuckPending(@Param("minutes") int minutes);

    @Override
    @Insert("""
            INSERT INTO FreeholdContractOfferPayment (offerId, realtyRegionId, offererPartyId, placedBy, offerPrice, paymentDeadline,
                                                      currentPayment, totalDue, acceptedBy)
            SELECT sco.offerId, rr.realtyRegionId, sco.offererPartyId, sco.placedBy, sco.offerPrice, #{paymentDeadline}, 0, #{totalDue},
                   #{acceptedBy}
            FROM FreeholdContractOffer sco
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sco.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sco.offererPartyId = #{offererPartyId}
            """)
    int insertPayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                      @Param("worldId") @NotNull UUID worldId,
                      @Param("offererPartyId") int offererPartyId,
                      @Param("offerPrice") double offerPrice,
                      @Param("paymentDeadline") @NotNull LocalDateTime paymentDeadline,
                      @Param("totalDue") double totalDue,
                      @Param("acceptedBy") @Nullable UUID acceptedBy);

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            SET scop.currentPayment = #{payment}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scop.offererPartyId = #{offererPartyId}
            """)
    int updatePayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                      @Param("worldId") @NotNull UUID worldId,
                      @Param("offererPartyId") int offererPartyId,
                      @Param("payment") double payment);

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            SET scop.currentPayment = #{newPayment}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scop.offererPartyId = #{offererPartyId}
            AND scop.currentPayment = #{expectedCurrent}
            """)
    int atomicUpdatePayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                            @Param("worldId") @NotNull UUID worldId,
                            @Param("offererPartyId") int offererPartyId,
                            @Param("expectedCurrent") double expectedCurrent,
                            @Param("newPayment") double newPayment);

    @Override
    @Update("""
            UPDATE FreeholdContractOfferPayment
            SET paymentDeadline = GREATEST(paymentDeadline, NOW() + INTERVAL #{durationSeconds} SECOND)
            WHERE oldRules = FALSE
            AND paymentDeadline < NOW() + INTERVAL #{durationSeconds} SECOND
            """)
    int pauseNewRulesDeadlines(@Param("durationSeconds") long durationSeconds);

    @Override
    @Delete("""
            DELETE FROM FreeholdContractOfferPayment
            WHERE offerId = #{offerId}
            """)
    int deleteByOfferId(@Param("offerId") int offerId);

    @Override
    @Delete("""
            DELETE scop FROM FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int deleteByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                       @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT COUNT(*) > 0
            FROM FreeholdContractOfferPayment scop
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scop.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    boolean existsByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                           @Param("worldId") @NotNull UUID worldId);

}
