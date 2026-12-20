package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.database.entity.PlotAccessMemberEntity;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Base mapper interface for the {@code PlotAccessMember} table: the WorldGuard members Realty added
 * because of an entry, so that losing a role removes only them.
 * SQL annotations are provided by database-specific sub-interfaces.
 *
 * @see PlotAccessMemberEntity
 */
public interface PlotAccessMemberMapper {

    /** Records the member, or does nothing when it is recorded already. */
    int insert(int realtyRegionId, @NotNull UUID playerUuid);

    @NotNull List<PlotAccessMemberEntity> selectByRegion(int realtyRegionId);

    @NotNull List<PlotAccessMemberEntity> selectAll();

    int delete(int realtyRegionId, @NotNull UUID playerUuid);

    int deleteByRegion(int realtyRegionId);
}
