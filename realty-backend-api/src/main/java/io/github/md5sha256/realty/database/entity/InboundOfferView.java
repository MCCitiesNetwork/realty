package io.github.md5sha256.realty.database.entity;

import io.github.md5sha256.realty.api.Party;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Read-only view of an offer received on a region.
 *
 * @param worldGuardRegionId WG region ID (from RealtyRegion)
 * @param worldId            World UUID (from RealtyRegion)
 * @param titleHolder        Party that holds the region, or null when nobody does
 * @param offerer            Party that made the offer
 * @param placedBy           Player who placed it for that party
 * @param offerPrice         Offered price
 * @param offerTime          When the offer was placed
 * @param currentPayment     Amount paid so far (null if not yet accepted)
 * @param paymentDeadline    Payment deadline (null if not yet accepted)
 */
public record InboundOfferView(
        @NotNull String worldGuardRegionId,
        @NotNull UUID worldId,
        @Nullable Party titleHolder,
        @NotNull Party offerer,
        @NotNull UUID placedBy,
        double offerPrice,
        @NotNull LocalDateTime offerTime,
        @Nullable Double currentPayment,
        @Nullable LocalDateTime paymentDeadline
) {

    public boolean accepted() {
        return paymentDeadline != null;
    }
}
