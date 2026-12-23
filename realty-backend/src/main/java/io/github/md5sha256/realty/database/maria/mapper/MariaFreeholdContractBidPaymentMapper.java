package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.mapper.FreeholdContractBidPaymentMapper;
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
 * MariaDB-specific MyBatis mapper for query operations on the {@code FreeholdContractBidPayment} table.
 *
 * @see FreeholdContractBidPaymentEntity
 */
public interface MariaFreeholdContractBidPaymentMapper extends FreeholdContractBidPaymentMapper {

    @Override
    @Select("""
            SELECT scbp.bidId, scbp.freeholdContractAuctionId, scbp.realtyRegionId, scbp.bidderPartyId, scbp.placedBy,
                   scbp.bidPrice, scbp.paymentDeadline, scbp.currentPayment, scbp.totalDue, scbp.oldRules,
                   scbp.pendingPayment, scbp.pendingSince
            FROM FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    @Results(id = "bidPaymentRow")
    @ConstructorArgs({
            @Arg(column = "bidId", javaType = int.class),
            @Arg(column = "freeholdContractAuctionId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "bidderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "bidPrice", javaType = double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = double.class),
            @Arg(column = "totalDue", javaType = double.class),
            @Arg(column = "oldRules", javaType = boolean.class),
            @Arg(column = "pendingPayment", javaType = double.class),
            @Arg(column = "pendingSince", javaType = LocalDateTime.class)
    })
    @Nullable FreeholdContractBidPaymentEntity selectByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                                           @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT scbp.bidId, scbp.freeholdContractAuctionId, scbp.realtyRegionId, scbp.bidderPartyId, scbp.placedBy,
                   scbp.bidPrice, scbp.paymentDeadline, scbp.currentPayment, scbp.totalDue, scbp.oldRules,
                   scbp.pendingPayment, scbp.pendingSince
            FROM FreeholdContractBidPayment scbp
            WHERE scbp.paymentDeadline < NOW()
            """)
    @ConstructorArgs({
            @Arg(column = "bidId", javaType = int.class),
            @Arg(column = "freeholdContractAuctionId", javaType = int.class),
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "bidderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "bidPrice", javaType = double.class),
            @Arg(column = "paymentDeadline", javaType = LocalDateTime.class),
            @Arg(column = "currentPayment", javaType = double.class),
            @Arg(column = "totalDue", javaType = double.class),
            @Arg(column = "oldRules", javaType = boolean.class),
            @Arg(column = "pendingPayment", javaType = double.class),
            @Arg(column = "pendingSince", javaType = LocalDateTime.class)
    })
    @NotNull List<FreeholdContractBidPaymentEntity> selectAllExpired();

    @Override
    @Select("""
            SELECT scbp.bidId, scbp.freeholdContractAuctionId, scbp.realtyRegionId, scbp.bidderPartyId, scbp.placedBy,
                   scbp.bidPrice, scbp.paymentDeadline, scbp.currentPayment, scbp.totalDue, scbp.oldRules,
                   scbp.pendingPayment, scbp.pendingSince
            FROM FreeholdContractBidPayment scbp
            WHERE scbp.bidId = #{bidId}
            AND scbp.paymentDeadline < NOW()
            """)
    @ResultMap("bidPaymentRow")
    @Nullable FreeholdContractBidPaymentEntity selectExpiredById(@Param("bidId") int bidId);

    @Override
    @Select("""
            SELECT scbp.bidId, scbp.freeholdContractAuctionId, scbp.realtyRegionId, scbp.bidderPartyId, scbp.placedBy,
                   scbp.bidPrice, scbp.paymentDeadline, scbp.currentPayment, scbp.totalDue, scbp.oldRules,
                   scbp.pendingPayment, scbp.pendingSince
            FROM FreeholdContractBidPayment scbp
            WHERE ROUND(scbp.currentPayment, 2) >= ROUND(scbp.totalDue, 2)
            AND scbp.pendingPayment = 0
            ORDER BY scbp.bidId
            """)
    @ResultMap("bidPaymentRow")
    @NotNull List<FreeholdContractBidPaymentEntity> selectFullyPaidUnfinalized();

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment
            SET pendingPayment = #{amount}, pendingSince = NOW()
            WHERE bidId = #{bidId}
            AND pendingPayment = 0
            AND currentPayment = #{expectedCurrent}
            """)
    int recordPending(@Param("bidId") int bidId, @Param("expectedCurrent") double expectedCurrent,
                      @Param("amount") double amount);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            SET scbp.currentPayment = scbp.currentPayment + scbp.pendingPayment,
                scbp.pendingPayment = 0,
                scbp.pendingSince = NULL
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scbp.bidderPartyId = #{bidderPartyId}
            AND scbp.pendingPayment > 0
            AND ABS(scbp.pendingPayment - #{amount}) < 0.005
            """)
    int confirmPending(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                       @Param("worldId") @NotNull UUID worldId,
                       @Param("bidderPartyId") int bidderPartyId,
                       @Param("amount") double amount);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            SET scbp.pendingPayment = 0,
                scbp.pendingSince = NULL
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scbp.bidderPartyId = #{bidderPartyId}
            AND scbp.pendingPayment > 0
            AND ABS(scbp.pendingPayment - #{amount}) < 0.005
            """)
    int clearPending(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                     @Param("worldId") @NotNull UUID worldId,
                     @Param("bidderPartyId") int bidderPartyId,
                     @Param("amount") double amount);

    @Override
    @Select("""
            SELECT scbp.bidId, scbp.freeholdContractAuctionId, scbp.realtyRegionId, scbp.bidderPartyId, scbp.placedBy,
                   scbp.bidPrice, scbp.paymentDeadline, scbp.currentPayment, scbp.totalDue, scbp.oldRules,
                   scbp.pendingPayment, scbp.pendingSince
            FROM FreeholdContractBidPayment scbp
            WHERE scbp.pendingPayment > 0
            AND scbp.pendingSince < NOW() - INTERVAL #{minutes} MINUTE
            ORDER BY scbp.bidId
            """)
    @ResultMap("bidPaymentRow")
    @NotNull List<FreeholdContractBidPaymentEntity> selectStuckPending(@Param("minutes") int minutes);

    @Override
    @Insert("""
            INSERT INTO FreeholdContractBidPayment (bidId, freeholdContractAuctionId, realtyRegionId, bidderPartyId, placedBy, bidPrice, paymentDeadline, currentPayment, totalDue)
            SELECT scb.bidId, scb.freeholdContractAuctionId, sca.realtyRegionId, scb.bidderPartyId, scb.placedBy, scb.bidPrice, #{paymentDeadline}, 0, #{totalDue}
            FROM FreeholdContractBid scb
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scb.freeholdContractAuctionId
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sca.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scb.bidderPartyId = #{bidderPartyId}
            AND sca.ended = FALSE
            ORDER BY scb.bidPrice DESC
            LIMIT 1
            """)
    int insertPayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                      @Param("worldId") @NotNull UUID worldId,
                      @Param("bidderPartyId") int bidderPartyId,
                      @Param("bidPrice") double bidPrice,
                      @Param("paymentDeadline") @NotNull LocalDateTime paymentDeadline,
                      @Param("totalDue") double totalDue);

    @Override
    @Insert("""
            INSERT INTO FreeholdContractBidPayment (bidId, freeholdContractAuctionId, realtyRegionId, bidderPartyId, placedBy, bidPrice, paymentDeadline, currentPayment, totalDue)
            SELECT scb.bidId, scb.freeholdContractAuctionId, sca.realtyRegionId, scb.bidderPartyId, scb.placedBy, scb.bidPrice, #{paymentDeadline}, 0, scb.bidPrice
            FROM FreeholdContractBid scb
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scb.freeholdContractAuctionId
            WHERE scb.freeholdContractAuctionId = #{freeholdContractAuctionId}
            AND scb.bidderPartyId NOT IN (
                SELECT defaulted.bidderPartyId
                FROM FreeholdContractBid defaulted
                WHERE defaulted.freeholdContractAuctionId = #{freeholdContractAuctionId}
                AND defaulted.bidPrice >= #{missedBidPrice}
            )
            ORDER BY scb.bidPrice DESC
            LIMIT 1
            """)
    int insertNextPayment(@Param("freeholdContractAuctionId") int freeholdContractAuctionId,
                          @Param("missedBidPrice") double missedBidPrice,
                          @Param("paymentDeadline") @NotNull LocalDateTime paymentDeadline);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment
            SET totalDue = #{totalDue}
            WHERE bidId = #{bidId}
            """)
    int updateTotalDue(@Param("bidId") int bidId, @Param("totalDue") double totalDue);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            SET scbp.currentPayment = #{payment}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scbp.bidderPartyId = #{bidderPartyId}
            """)
    int updatePayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                      @Param("worldId") @NotNull UUID worldId,
                      @Param("bidderPartyId") int bidderPartyId,
                      @Param("payment") double payment);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            SET scbp.currentPayment = #{newPayment}
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND scbp.bidderPartyId = #{bidderPartyId}
            AND scbp.currentPayment = #{expectedCurrent}
            """)
    int atomicUpdatePayment(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                            @Param("worldId") @NotNull UUID worldId,
                            @Param("bidderPartyId") int bidderPartyId,
                            @Param("expectedCurrent") double expectedCurrent,
                            @Param("newPayment") double newPayment);

    @Override
    @Update("""
            UPDATE FreeholdContractBidPayment scbp
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scbp.freeholdContractAuctionId
            SET scbp.paymentDeadline = GREATEST(scbp.paymentDeadline,
                    NOW() + INTERVAL sca.paymentDurationSeconds SECOND)
            WHERE scbp.oldRules = FALSE
            AND scbp.paymentDeadline < NOW() + INTERVAL sca.paymentDurationSeconds SECOND
            """)
    int pauseNewRulesDeadlines();

    @Override
    @Delete("""
            DELETE FROM FreeholdContractBidPayment
            WHERE bidId = #{bidId}
            """)
    int deleteByBidId(@Param("bidId") int bidId);

    @Override
    @Delete("""
            DELETE scbp FROM FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    int deleteByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                       @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT COUNT(*) > 0
            FROM FreeholdContractBidPayment scbp
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = scbp.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            """)
    boolean existsByRegion(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                           @Param("worldId") @NotNull UUID worldId);

}
