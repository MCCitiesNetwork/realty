package io.github.md5sha256.realty.database.entity;

import io.github.md5sha256.realty.api.Party;
import org.jetbrains.annotations.NotNull;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A bid on an auction.
 *
 * @param bidder   the party that bid
 * @param placedBy the player who placed the bid for it
 */
public record FreeholdContractBid(int freeholdContractId, @NotNull Party bidder, @NotNull UUID placedBy, double bidAmount, @NotNull LocalDateTime bidTime) {
}
