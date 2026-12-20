package io.github.md5sha256.realty.database.maria.mapper;

import io.github.md5sha256.realty.database.entity.PlotAccessMemberEntity;
import io.github.md5sha256.realty.database.mapper.PlotAccessMemberMapper;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * MariaDB-specific MyBatis mapper for the {@code PlotAccessMember} table.
 */
public interface MariaPlotAccessMemberMapper extends PlotAccessMemberMapper {

    @Override
    @Insert("""
            INSERT INTO PlotAccessMember (realtyRegionId, playerUuid)
            VALUES (#{realtyRegionId}, #{playerUuid})
            ON DUPLICATE KEY UPDATE playerUuid = playerUuid
            """)
    int insert(@Param("realtyRegionId") int realtyRegionId, @Param("playerUuid") @NotNull UUID playerUuid);

    @Override
    @Select("""
            SELECT realtyRegionId, playerUuid
            FROM PlotAccessMember
            WHERE realtyRegionId = #{realtyRegionId}
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "playerUuid", javaType = UUID.class)
    })
    @NotNull List<PlotAccessMemberEntity> selectByRegion(@Param("realtyRegionId") int realtyRegionId);

    @Override
    @Select("""
            SELECT realtyRegionId, playerUuid
            FROM PlotAccessMember
            """)
    @ConstructorArgs({
            @Arg(column = "realtyRegionId", javaType = int.class),
            @Arg(column = "playerUuid", javaType = UUID.class)
    })
    @NotNull List<PlotAccessMemberEntity> selectAll();

    @Override
    @Delete("""
            DELETE FROM PlotAccessMember
            WHERE realtyRegionId = #{realtyRegionId}
            AND playerUuid = #{playerUuid}
            """)
    int delete(@Param("realtyRegionId") int realtyRegionId, @Param("playerUuid") @NotNull UUID playerUuid);

    @Override
    @Delete("""
            DELETE FROM PlotAccessMember
            WHERE realtyRegionId = #{realtyRegionId}
            """)
    int deleteByRegion(@Param("realtyRegionId") int realtyRegionId);
}
