package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.mapper.FreeholdContractBidMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;


public interface MariaFreeholdContractBidMapper extends FreeholdContractBidMapper {

    @Override
    @Select("""
            SELECT scb.freeholdContractAuctionId, scb.bidderPartyId, scb.placedBy, scb.bidPrice, scb.bidTime
            FROM FreeholdContractBid scb
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scb.freeholdContractAuctionId
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sca.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sca.ended = FALSE
            ORDER BY scb.bidPrice DESC
            LIMIT 1
            """)
    @ConstructorArgs({
            @Arg(column = "freeholdContractAuctionId", javaType = int.class),
            @Arg(column = "bidderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "bidPrice", javaType = double.class),
            @Arg(column = "bidTime", javaType = java.time.LocalDateTime.class)
    })
    @Nullable FreeholdContractBid selectHighestBid(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                               @Param("worldId") @NotNull UUID worldId);

    @Override
    @Select("""
            SELECT freeholdContractAuctionId, bidderPartyId, placedBy, bidPrice, bidTime
            FROM FreeholdContractBid
            WHERE bidId = #{bidId}
            """)
    @ConstructorArgs({
            @Arg(column = "freeholdContractAuctionId", javaType = int.class),
            @Arg(column = "bidderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "bidPrice", javaType = double.class),
            @Arg(column = "bidTime", javaType = java.time.LocalDateTime.class)
    })
    @Nullable FreeholdContractBid selectById(@Param("bidId") int bidId);

    @Override
    @Select("""
            SELECT scb.freeholdContractAuctionId, scb.bidderPartyId, scb.placedBy, scb.bidPrice, scb.bidTime
            FROM FreeholdContractBid scb
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scb.freeholdContractAuctionId
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sca.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sca.ended = FALSE
            AND scb.bidPrice = (
                SELECT MAX(own.bidPrice)
                FROM FreeholdContractBid own
                WHERE own.freeholdContractAuctionId = scb.freeholdContractAuctionId
                AND own.bidderPartyId = scb.bidderPartyId
            )
            ORDER BY scb.bidId
            """)
    @ConstructorArgs({
            @Arg(column = "freeholdContractAuctionId", javaType = int.class),
            @Arg(column = "bidderPartyId", javaType = Party.class, select = PartySql.SELECT_BY_ID),
            @Arg(column = "placedBy", javaType = UUID.class),
            @Arg(column = "bidPrice", javaType = double.class),
            @Arg(column = "bidTime", javaType = java.time.LocalDateTime.class)
    })
    @NotNull List<FreeholdContractBid> selectDistinctBidders(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                                              @Param("worldId") @NotNull UUID worldId);

    @Override
    @Insert("""
            INSERT INTO FreeholdContractBid (freeholdContractAuctionId, bidderPartyId, placedBy, bidPrice)
            SELECT #{bid.freeholdContractId}, #{bidderPartyId}, #{bid.placedBy}, #{bid.bidAmount}
            FROM FreeholdContractAuction sca
            WHERE sca.freeholdContractAuctionId = #{bid.freeholdContractId}
            AND NOW() >= sca.startDate
            AND NOW() < COALESCE(
                (SELECT MAX(scb2.bidTime) FROM FreeholdContractBid scb2 WHERE scb2.freeholdContractAuctionId = sca.freeholdContractAuctionId),
                sca.startDate
            ) + INTERVAL sca.biddingDurationSeconds SECOND
            AND #{bid.bidAmount} >= sca.minBid
            AND (
                NOT EXISTS (SELECT 1 FROM FreeholdContractBid scb WHERE scb.freeholdContractAuctionId = #{bid.freeholdContractId})
                OR (
                    #{bid.bidAmount} > (SELECT MAX(scb.bidPrice) FROM FreeholdContractBid scb WHERE scb.freeholdContractAuctionId = #{bid.freeholdContractId})
                    AND #{bid.bidAmount} >= (SELECT MAX(scb.bidPrice) + sca.minStep FROM FreeholdContractBid scb WHERE scb.freeholdContractAuctionId = #{bid.freeholdContractId})
                    AND #{bidderPartyId} != (SELECT scb.bidderPartyId FROM FreeholdContractBid scb WHERE scb.freeholdContractAuctionId = #{bid.freeholdContractId} ORDER BY scb.bidPrice DESC LIMIT 1)
                )
            )
            """)
    int performContractBid(@Param("bid") @NotNull FreeholdContractBid bid, @Param("bidderPartyId") int bidderPartyId);

    @Override
    @Delete("""
            DELETE scb
            FROM FreeholdContractBid scb
            INNER JOIN FreeholdContractAuction sca ON sca.freeholdContractAuctionId = scb.freeholdContractAuctionId
            INNER JOIN RealtyRegion rr ON rr.realtyRegionId = sca.realtyRegionId
            WHERE rr.worldGuardRegionId = #{worldGuardRegionId}
            AND rr.worldId = #{worldId}
            AND sca.ended = FALSE
            AND scb.bidderPartyId = #{bidderPartyId}
            """)
    int deleteByBidder(@Param("worldGuardRegionId") @NotNull String worldGuardRegionId,
                       @Param("worldId") @NotNull UUID worldId,
                       @Param("bidderPartyId") int bidderPartyId);
}
