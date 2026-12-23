package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyType;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Who a sender names in {@code /realty add} and {@code /realty remove}: a {@link PartyName}, or a
 * firm and one of its roles, such as {@code bus:Acme/Architect}. A firm's name cannot contain
 * {@code /}, so the first one ends it.
 *
 * @param role the firm's role, or {@code ""} for everyone
 */
public record PlotAccessName(@NotNull PartyName name, @NotNull String role) {

    private static final char SEPARATOR = '/';

    /** Either a name, or the refusal to show. */
    public sealed interface Parsed {
        record Ok(@NotNull PlotAccessName name) implements Parsed {}

        record Refused(@NotNull PartyRefusal refusal) implements Parsed {}
    }

    /** Parses what a sender typed. Does no I/O. */
    public static @NotNull Parsed parse(@NotNull String typed) {
        return switch (PartyName.parse(typed)) {
            case PartyName.Typed firm when firm.type() == PartyType.BUSINESS -> split(firm.name(), typed);
            case PartyName.Bare bare when bare.name().indexOf(SEPARATOR) >= 0 ->
                    needsPrefix(split(bare.name(), typed), typed);
            case PartyName name -> new Parsed.Ok(new PlotAccessName(name, ""));
            // An id is digits only, so an id and a role are first refused as an id.
            case PartyRefusal refusal when refusal.messageKey().equals(MessageKeys.PARTY_INVALID_ID)
                    && typed.indexOf(SEPARATOR) >= 0 -> splitId(refusal, typed);
            case PartyRefusal refusal -> new Parsed.Refused(refusal);
        };
    }

    private static @NotNull Parsed splitId(@NotNull PartyRefusal refusal, @NotNull String typed) {
        int separator = typed.indexOf(SEPARATOR);
        String role = typed.substring(separator + 1);
        return switch (PartyName.parse(typed.substring(0, separator))) {
            case PartyName.TypedId id when id.type() == PartyType.BUSINESS -> named(id, role, typed);
            case PartyName.Id id -> needsPrefix(
                    named(new PartyName.TypedId(PartyType.BUSINESS, id.accountId()), role, typed), typed);
            default -> new Parsed.Refused(refusal);
        };
    }

    private static @NotNull Parsed split(@NotNull String firmAndRole, @NotNull String typed) {
        int separator = firmAndRole.indexOf(SEPARATOR);
        if (separator < 0) {
            return new Parsed.Ok(new PlotAccessName(new PartyName.Typed(PartyType.BUSINESS, firmAndRole), ""));
        }
        String firm = firmAndRole.substring(0, separator);
        if (firm.isBlank()) {
            return new Parsed.Refused(new PartyRefusal(MessageKeys.PARTY_EMPTY_NAME, typed));
        }
        return named(new PartyName.Typed(PartyType.BUSINESS, firm), firmAndRole.substring(separator + 1), typed);
    }

    private static @NotNull Parsed named(@NotNull PartyName firm, @NotNull String role, @NotNull String typed) {
        return role.isBlank() ? new Parsed.Refused(new PartyRefusal(MessageKeys.PARTY_EMPTY_NAME, typed))
                : new Parsed.Ok(new PlotAccessName(firm, role));
    }

    private static @NotNull Parsed needsPrefix(@NotNull Parsed meant, @NotNull String typed) {
        return meant instanceof Parsed.Ok(PlotAccessName name)
                ? new Parsed.Refused(new PartyRefusal(MessageKeys.ACCESS_ROLE_NEEDS_PREFIX, typed,
                        Map.of(PartyPlaceholders.EXAMPLE, name.typed())))
                : meant;
    }

    /** What a sender types for this, which {@link #parse} reads back as it. */
    public @NotNull String typed() {
        if (this.role.isEmpty()) {
            return this.name.typed();
        }
        return this.name instanceof PartyName.Typed firm
                ? firm.type().typed(firm.name() + SEPARATOR + this.role)
                : this.name.typed() + SEPARATOR + this.role;
    }
}
