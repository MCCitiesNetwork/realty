package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.util.PartyNames;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The "Fees on sale" line of {@code /realty info}, rendered from the shipped messages.yml. */
class InfoCommandFeesTest {

    private static final MessageContainer MESSAGES = ShippedMessages.load();

    private static String feesText(List<RealtyBackend.FeeListing> fees) {
        return PlainText.plain(InfoCommand.feesOnSale(MESSAGES, fees));
    }

    @Test
    void eachFee_showsItsRateAndWhoPays() {
        List<RealtyBackend.FeeListing> fees = List.of(
                new RealtyBackend.FeeListing("townville-levy", null, FeeSide.BUYER, "2–8% by plots held", true, null),
                new RealtyBackend.FeeListing("agent fee", Party.personal(UUID.randomUUID()), FeeSide.SELLER, "3%",
                        false, "agent"));

        assertEquals("townville-levy 2–8% by plots held (buyer pays), "
                + "agent fee 3% (seller pays, awaiting the seller's approval)", feesText(fees));
    }

    @Test
    void noFees_saysNone() {
        assertEquals("None", feesText(List.of()));
    }

    @Test
    void feesThatCannotBeListed_showAsNone_andAreLoggedFine() {
        java.util.logging.Logger logger = java.util.logging.Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setLevel(java.util.logging.Level.ALL);
        List<java.util.logging.LogRecord> logged = new java.util.ArrayList<>();
        logger.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                logged.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });

        List<RealtyBackend.FeeListing> fees = InfoCommand.feesOrNone(
                java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("db down")), logger).join();

        assertEquals(List.of(), fees);
        assertEquals(1, logged.size());
        assertEquals(java.util.logging.Level.FINE, logged.getFirst().getLevel());
    }

    @Test
    void members_showsEntriesAsTyped_andPeopleLetInByOneInNoList() {
        UUID steve = UUID.randomUUID();
        UUID anna = UUID.randomUUID();

        assertEquals("Anna, " + PartyNames.group("builders") + ", bus:Acme/Architect",
                InfoCommand.members(Set.of(steve, anna), Set.of("builders"), Set.of(steve),
                        List.of("bus:Acme/Architect"), player -> player.equals(anna) ? "Anna" : "Steve"));
    }

    @Test
    void members_withNobody_saysNone() {
        assertEquals("None", InfoCommand.members(Set.of(), Set.of(), Set.of(), List.of(), UUID::toString));
    }
}
