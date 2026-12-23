package io.github.md5sha256.realty.database.maria;

import io.github.md5sha256.realty.database.SqlSessionWrapper;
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
import io.github.md5sha256.realty.database.maria.mapper.MariaActivityMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaAgentHistoryMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaContractMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractAgentInviteMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractAuctionMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractBidMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractBidPaymentMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractOfferMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractOfferPaymentMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdContractSanctionedAuctioneerMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaFreeholdHistoryMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaLeaseholdContractMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaLeaseholdHistoryMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaLeaseholdModificationMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaLevyChoiceMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaPartyMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaPendingRefundMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaPlotAccessMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaPlotAccessMemberMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRealtyRegionMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRealtySchematicMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRealtySignMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRealtyWorldMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRegionFeeMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaRegionTagMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaSaleFeeMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaSearchMapper;
import io.github.md5sha256.realty.database.maria.mapper.MariaStatisticsMapper;
import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

public record MariaSqlSession(@NotNull SqlSession session) implements SqlSessionWrapper {

    @Override
    public @NotNull ContractMapper contractMapper() {
        return session.getMapper(MariaContractMapper.class);
    }

    @Override
    public @NotNull PartyMapper partyMapper() {
        return session.getMapper(MariaPartyMapper.class);
    }

    @Override
    public @NotNull LeaseholdContractMapper leaseholdContractMapper() {
        return session.getMapper(MariaLeaseholdContractMapper.class);
    }

    @Override
    public @NotNull LeaseholdModificationMapper leaseholdModificationMapper() {
        return session.getMapper(MariaLeaseholdModificationMapper.class);
    }

    @Override
    public @NotNull RealtyRegionMapper realtyRegionMapper() {
        return session.getMapper(MariaRealtyRegionMapper.class);
    }

    @Override
    public @NotNull FreeholdHistoryMapper freeholdHistoryMapper() {
        return session.getMapper(MariaFreeholdHistoryMapper.class);
    }

    @Override
    public @NotNull LeaseholdHistoryMapper leaseholdHistoryMapper() {
        return session.getMapper(MariaLeaseholdHistoryMapper.class);
    }

    @Override
    public @NotNull FreeholdContractAuctionMapper freeholdContractAuctionMapper() {
        return session.getMapper(MariaFreeholdContractAuctionMapper.class);
    }

    @Override
    public @NotNull FreeholdContractBidMapper freeholdContractBidMapper() {
        return session.getMapper(MariaFreeholdContractBidMapper.class);
    }

    @Override
    public @NotNull FreeholdContractBidPaymentMapper freeholdContractBidPaymentMapper() {
        return session.getMapper(MariaFreeholdContractBidPaymentMapper.class);
    }

    @Override
    public @NotNull FreeholdContractMapper freeholdContractMapper() {
        return session.getMapper(MariaFreeholdContractMapper.class);
    }

    @Override
    public @NotNull FreeholdContractOfferMapper freeholdContractOfferMapper() {
        return session.getMapper(MariaFreeholdContractOfferMapper.class);
    }

    @Override
    public @NotNull FreeholdContractOfferPaymentMapper freeholdContractOfferPaymentMapper() {
        return session.getMapper(MariaFreeholdContractOfferPaymentMapper.class);
    }

    @Override
    public @NotNull FreeholdContractSanctionedAuctioneerMapper freeholdContractSanctionedAuctioneerMapper() {
        return session.getMapper(MariaFreeholdContractSanctionedAuctioneerMapper.class);
    }

    @Override
    public @NotNull FreeholdContractAgentInviteMapper freeholdContractAgentInviteMapper() {
        return session.getMapper(MariaFreeholdContractAgentInviteMapper.class);
    }

    @Override
    public @NotNull AgentHistoryMapper agentHistoryMapper() {
        return session.getMapper(MariaAgentHistoryMapper.class);
    }

    @Override
    public @NotNull RealtySignMapper realtySignMapper() {
        return session.getMapper(MariaRealtySignMapper.class);
    }

    @Override
    public @NotNull RegionTagMapper regionTagMapper() {
        return session.getMapper(MariaRegionTagMapper.class);
    }

    @Override
    public @NotNull SearchMapper searchMapper() {
        return session.getMapper(MariaSearchMapper.class);
    }

    @Override
    public @NotNull ActivityMapper activityMapper() {
        return session.getMapper(MariaActivityMapper.class);
    }

    @Override
    public @NotNull StatisticsMapper statisticsMapper() {
        return session.getMapper(MariaStatisticsMapper.class);
    }

    @Override
    public @NotNull RealtyWorldMapper realtyWorldMapper() {
        return session.getMapper(MariaRealtyWorldMapper.class);
    }

    @Override
    public @NotNull RealtySchematicMapper realtySchematicMapper() {
        return session.getMapper(MariaRealtySchematicMapper.class);
    }

    @Override
    public @NotNull RegionFeeMapper regionFeeMapper() {
        return session.getMapper(MariaRegionFeeMapper.class);
    }

    @Override
    public @NotNull LevyChoiceMapper levyChoiceMapper() {
        return session.getMapper(MariaLevyChoiceMapper.class);
    }

    @Override
    public @NotNull PlotAccessMapper plotAccessMapper() {
        return session.getMapper(MariaPlotAccessMapper.class);
    }

    @Override
    public @NotNull PlotAccessMemberMapper plotAccessMemberMapper() {
        return session.getMapper(MariaPlotAccessMemberMapper.class);
    }

    @Override
    public @NotNull SaleFeeMapper saleFeeMapper() {
        return session.getMapper(MariaSaleFeeMapper.class);
    }

    @Override
    public @NotNull PendingRefundMapper pendingRefundMapper() {
        return session.getMapper(MariaPendingRefundMapper.class);
    }

    @Override
    public void close() {
        session.close();
    }
}
