package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public interface FreeholdContractBidMapper {

    @Nullable FreeholdContractBid selectHighestBid(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    @Nullable FreeholdContractBid selectById(int bidId);

    /** The highest bid of each party that bid on the region's running auction, in the order they first bid that high. */
    @NotNull List<FreeholdContractBid> selectDistinctBidders(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /** @param bidderPartyId the party id of {@code bid.bidder()} */
    int performContractBid(@NotNull FreeholdContractBid bid, int bidderPartyId);

    /** Withdraws every bid the party made on the region's running auction. */
    int deleteByBidder(@NotNull String worldGuardRegionId, @NotNull UUID worldId, int bidderPartyId);
}
