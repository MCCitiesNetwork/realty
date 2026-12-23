package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.OfferListingRow;
import io.github.md5sha256.realty.database.entity.PlotOwnerCount;
import io.github.md5sha256.realty.database.entity.TitleHeldRegionTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Base mapper interface for CRUD operations on the {@code FreeholdContract} table.
 * SQL annotations are provided by database-specific sub-interfaces.
 *
 * @see FreeholdContractEntity
 */
public interface FreeholdContractMapper {

    /**
     * Inserts a new row into the {@code FreeholdContract} table.
     *
     * <p>The {@code regionId} parameter identifies the {@code RealtyRegion} this contract belongs
     * to. It is not stored directly on the {@code FreeholdContract} row (that association lives in the
     * {@code Contract} table), but implementations may use it for subquery-based validation or
     * linking.
     *
     * @param regionId    the {@code realtyRegionId} of the region being sold
     * @param price       the freehold price (must be &gt; 0), or {@code null} if not for freehold
     * @param authorityPartyId the {@code Party} row id of the authority overseeing the freehold
     * @param titleHolderPartyId party id of the current title holder
     * @return number of rows inserted (1 on success)
     */
    int insertFreehold(int regionId,
                   @Nullable Double price,
                   int authorityPartyId,
                   @Nullable Integer titleHolderPartyId);

    /**
     * Checks whether the given party is the authority on the freehold contract for the
     * specified WorldGuard region.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param authority          the party to check
     * @return {@code true} if the party is the authority on the region's freehold contract
     */
    boolean existsByRegionAndAuthority(@NotNull String worldGuardRegionId,
                                       @NotNull UUID worldId,
                                       @NotNull Party authority);

    /**
     * Checks whether the given player is the title holder on any freehold contract for the
     * specified WorldGuard region, joining through the {@code RealtyRegion} and
     * {@code Contract} tables.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param playerId           UUID of the player to check
     * @return {@code true} if the player is the title holder on at least one freehold contract
     */
    boolean existsByRegionAndTitleHolder(@NotNull String worldGuardRegionId,
                                         @NotNull UUID worldId,
                                         @NotNull UUID playerId);

    /**
     * Selects the freehold contract associated with a WorldGuard region, joining through
     * the {@code RealtyRegion} and {@code Contract} tables.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @return the freehold contract, or {@code null} if none exists
     */
    @Nullable FreeholdContractEntity selectByRegion(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /**
     * Selects and row-locks ({@code FOR UPDATE}) the freehold contract associated with a
     * WorldGuard region, joining through the {@code RealtyRegion} and {@code Contract} tables.
     *
     * <p>This is the cross-process serialization point for the region's offer lifecycle
     * (place / accept / pay / finalize / reject / withdraw): every such read-modify-write holds
     * this lock for its transaction, so they cannot interleave with one another even when one
     * originates in another process (e.g. the web/REST API). Plain {@code UPDATE}/{@code DELETE}
     * statements on the same row block behind the holder. Acquire this before any auction-row
     * lock to respect the region &rarr; contract &rarr; auction lock order.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @return the freehold contract, or {@code null} if none exists (no lock taken)
     */
    @Nullable FreeholdContractEntity selectByRegionForUpdate(@NotNull String worldGuardRegionId, @NotNull UUID worldId);

    /**
     * Updates the price and title holder on the freehold contract associated with a
     * WorldGuard region, joining through the {@code RealtyRegion} and {@code Contract} tables.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param price              the new freehold price (must be &gt; 0)
     * @param titleHolderPartyId party id of the new title holder
     * @return number of rows updated (1 on success, 0 if no matching contract)
     */
    int updateFreeholdByRegion(@NotNull String worldGuardRegionId,
                           @NotNull UUID worldId,
                           double price,
                           @Nullable Integer titleHolderPartyId);

    /**
     * Updates only the price on the freehold contract associated with a WorldGuard region.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param price              the new freehold price (must be &gt; 0), or {@code null} to unset
     * @param guardTitleHolder   whether the write applies only while the title holder is
     *                           {@code requiredTitleHolderPartyId}; {@code false} makes it unconditional
     * @param requiredTitleHolderPartyId the title holder the write requires, compared null-safely, so
     *                           {@code null} requires that there is still no title holder;
     *                           ignored when {@code guardTitleHolder} is {@code false}
     * @param requiredAuthorityPartyId the party id the authority must still be, or {@code null}
     *                           for no authority condition; used while there is no title holder
     * @return number of rows updated (1 on success, 0 if no matching contract or the guard fails)
     */
    int updatePriceByRegion(@NotNull String worldGuardRegionId,
                            @NotNull UUID worldId,
                            @Nullable Double price,
                            boolean guardTitleHolder,
                            @Nullable Integer requiredTitleHolderPartyId,
                            @Nullable Integer requiredAuthorityPartyId);

    /**
     * Updates only the title holder on the freehold contract associated with a WorldGuard region.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param titleHolderPartyId party id of the new title holder, or {@code null} to clear
     * @param guardTitleHolder   whether the write applies only while the title holder is
     *                           {@code requiredTitleHolderPartyId}; {@code false} makes it unconditional
     * @param requiredTitleHolderPartyId the title holder the write requires, compared null-safely;
     *                           ignored when {@code guardTitleHolder} is {@code false}
     * @param requiredAuthorityPartyId the party id the authority must still be, or {@code null}
     *                           for no authority condition; used while there is no title holder
     * @return number of rows updated (1 on success, 0 if no matching contract or the guard fails)
     */
    int updateTitleHolderByRegion(@NotNull String worldGuardRegionId,
                                  @NotNull UUID worldId,
                                  @Nullable Integer titleHolderPartyId,
                                  boolean guardTitleHolder,
                                  @Nullable Integer requiredTitleHolderPartyId,
                                  @Nullable Integer requiredAuthorityPartyId);

    /**
     * Updates only the accepting-offers flag on the freehold contract associated with a WorldGuard region.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param acceptingOffers    whether the region should accept offers
     * @return number of rows updated (1 on success, 0 if no matching contract)
     */
    int updateAcceptingOffersByRegion(@NotNull String worldGuardRegionId,
                                      @NotNull UUID worldId,
                                      boolean acceptingOffers);

    /**
     * Updates only the authority on the freehold contract associated with a WorldGuard region.
     *
     * @param worldGuardRegionId the WorldGuard region identifier
     * @param worldId            UUID of the world containing the region
     * @param authorityPartyId   the {@code Party} row id of the new authority
     * @return number of rows updated (1 on success, 0 if no matching contract)
     */
    int updateAuthorityByRegion(@NotNull String worldGuardRegionId,
                                @NotNull UUID worldId,
                                int authorityPartyId);

    int atomicBuy(@NotNull String worldGuardRegionId,
                  @NotNull UUID worldId,
                  int buyerPartyId);

    int countAll();

    int countOccupied();

    double averagePrice();

    /**
     * Returns the number of freehold plots owned (as title holder) by each player.
     * Only players with at least one plot are included.
     */
    @NotNull List<PlotOwnerCount> selectPlotCountsByTitleHolder();

    /**
     * Every freehold that accepts offers, or has an accepted offer still being paid for, and has no
     * auction running. Ordered by region id.
     */
    @NotNull List<OfferListingRow> selectOfferListings();

    /**
     * One page of the same counts, ranked highest first.
     *
     * <p>Ties break on {@code titleHolderPartyId} so the order is total. Without that a
     * caller paging a leaderboard where many owners hold one plot each could see the
     * same owner twice, or miss one, as the database is free to order ties differently
     * between the two queries.</p>
     */
    @NotNull List<PlotOwnerCount> selectPlotCountsByTitleHolderPaged(int limit, int offset);

    /**
     * @return how many distinct players hold at least one plot
     */
    int countDistinctTitleHolders();

    /**
     * Enumerates every title-held freehold region together with its tags, for
     * per-property tax assessment. Returns one row per (region, tag); a region
     * with no tags yields a single row with {@code tagId == null}. Only freeholds
     * with a non-null title holder are included. Group by region to rebuild each
     * region's tag set, and by title holder to assess each owner.
     */
    @NotNull List<TitleHeldRegionTag> selectTitleHeldRegionTags();

    /**
     * Locks every freehold of the authority, so that no auction or offer can open on one of them
     * until the transaction ends.
     *
     * @return the locked freeholds' contract ids
     */
    @NotNull List<Integer> lockByAuthority(int authorityPartyId);

    /**
     * The regions of the authority's freeholds whose sale is open: an auction that has not ended,
     * or an offer none of which has been accepted.
     *
     * @return their {@code RealtyRegion.realtyRegionId}s, in ascending order
     */
    @NotNull List<Integer> selectOpenSaleRegionIdsByAuthority(int authorityPartyId);

}
