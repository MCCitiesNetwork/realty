package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.database.mapper.ActivityMapper;
import io.github.md5sha256.realty.database.mapper.AgentHistoryMapper;
import io.github.md5sha256.realty.database.mapper.ContractMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractAgentInviteMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractAuctionMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractBidMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractBidPaymentMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractOfferMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractOfferPaymentMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdContractSanctionedAuctioneerMapper;
import io.github.md5sha256.realty.database.mapper.FreeholdHistoryMapper;
import io.github.md5sha256.realty.database.mapper.LeaseholdContractMapper;
import io.github.md5sha256.realty.database.mapper.LeaseholdHistoryMapper;
import io.github.md5sha256.realty.database.mapper.LeaseholdModificationMapper;
import io.github.md5sha256.realty.database.mapper.LevyChoiceMapper;
import io.github.md5sha256.realty.database.mapper.PartyMapper;
import io.github.md5sha256.realty.database.mapper.PendingRefundMapper;
import io.github.md5sha256.realty.database.mapper.PlotAccessMapper;
import io.github.md5sha256.realty.database.mapper.PlotAccessMemberMapper;
import io.github.md5sha256.realty.database.mapper.RealtyRegionMapper;
import io.github.md5sha256.realty.database.mapper.RealtySchematicMapper;
import io.github.md5sha256.realty.database.mapper.RealtySignMapper;
import io.github.md5sha256.realty.database.mapper.RealtyWorldMapper;
import io.github.md5sha256.realty.database.mapper.RegionFeeMapper;
import io.github.md5sha256.realty.database.mapper.RegionTagMapper;
import io.github.md5sha256.realty.database.mapper.SaleFeeMapper;
import io.github.md5sha256.realty.database.mapper.SearchMapper;
import io.github.md5sha256.realty.database.mapper.StatisticsMapper;
import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;

public interface SqlSessionWrapper extends Closeable {

    @NotNull SqlSession session();

    @NotNull ContractMapper contractMapper();

    @NotNull PartyMapper partyMapper();

    @NotNull LeaseholdContractMapper leaseholdContractMapper();

    @NotNull LeaseholdModificationMapper leaseholdModificationMapper();

    @NotNull RealtyRegionMapper realtyRegionMapper();

    @NotNull FreeholdHistoryMapper freeholdHistoryMapper();

    @NotNull LeaseholdHistoryMapper leaseholdHistoryMapper();

    @NotNull FreeholdContractAuctionMapper freeholdContractAuctionMapper();

    @NotNull FreeholdContractBidMapper freeholdContractBidMapper();

    @NotNull FreeholdContractBidPaymentMapper freeholdContractBidPaymentMapper();

    @NotNull FreeholdContractMapper freeholdContractMapper();

    @NotNull FreeholdContractOfferMapper freeholdContractOfferMapper();

    @NotNull FreeholdContractOfferPaymentMapper freeholdContractOfferPaymentMapper();

    @NotNull FreeholdContractSanctionedAuctioneerMapper freeholdContractSanctionedAuctioneerMapper();

    @NotNull FreeholdContractAgentInviteMapper freeholdContractAgentInviteMapper();

    @NotNull AgentHistoryMapper agentHistoryMapper();

    @NotNull RealtySignMapper realtySignMapper();

    @NotNull RegionTagMapper regionTagMapper();

    @NotNull SearchMapper searchMapper();

    @NotNull ActivityMapper activityMapper();

    @NotNull StatisticsMapper statisticsMapper();

    @NotNull RealtyWorldMapper realtyWorldMapper();

    @NotNull RealtySchematicMapper realtySchematicMapper();

    @NotNull RegionFeeMapper regionFeeMapper();

    @NotNull LevyChoiceMapper levyChoiceMapper();

    @NotNull SaleFeeMapper saleFeeMapper();

    @NotNull PendingRefundMapper pendingRefundMapper();

    @NotNull PlotAccessMapper plotAccessMapper();

    @NotNull PlotAccessMemberMapper plotAccessMemberMapper();

    @Override
    void close();
}
