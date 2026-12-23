package io.github.md5sha256.realty.database.entity;

import io.github.md5sha256.realty.api.Party;
import org.jetbrains.annotations.NotNull;


/**
 * How many freeholds a party holds.
 *
 * <p>The party id is read only to keep two owners apart: MyBatis merges rows that carry a nested
 * party and whose plain columns are equal, and two owners often hold the same number of plots.</p>
 */
public record PlotOwnerCount(int titleHolderPartyId, @NotNull Party titleHolder, int plotCount) {}
