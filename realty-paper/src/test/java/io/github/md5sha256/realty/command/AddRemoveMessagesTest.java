package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.access.AccessTarget;
import io.github.md5sha256.realty.access.PlotAccessEditor.AddResult;
import io.github.md5sha256.realty.access.PlotAccessEditor.RemoveResult;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.party.FirmStaff;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/** What {@code /realty add} and {@code /realty remove} answer, rendered from the shipped messages.yml. */
class AddRemoveMessagesTest {

    private static final AccessTarget STEVE = new AccessTarget.Player(UUID.randomUUID(), "Steve");
    private static final AccessTarget BUILDERS = new AccessTarget.Group("builders");
    private static final AccessTarget POLICE =
            new AccessTarget.Entry(new Party.Account(7, AccountKind.GOVERNMENT), "", "Police");
    private static final AccessTarget ACME = firm("");
    private static final AccessTarget ARCHITECTS = firm("Architect");

    private FirmStaff staff = accountId ->
            new FirmStaff.Result.Staff(3, false, UUID.randomUUID(), Map.of(), "Acme Inc");

    private static AccessTarget firm(String role) {
        return new AccessTarget.Entry(new Party.Account(5, AccountKind.BUSINESS), role, "Acme Inc");
    }

    private static PlotAccessEntity entry(int accountId, AccountKind kind, String role) {
        return new PlotAccessEntity(1, 1, accountId, kind, role, null, LocalDateTime.now());
    }

    private AccessNames names() {
        return new AccessNames(staff, accountId -> accountId == 7 ? "Police" : "#" + accountId);
    }

    private void assertAdded(String expected, AddResult result, AccessTarget target) {
        assertEnds(expected, PlainText.plain(
                new PlotAccessReplies(ShippedMessages.load(), names()).added(result, target, "plot1")));
    }

    private void assertRemoved(String expected, RemoveResult result, AccessTarget target) {
        assertEnds(expected, PlainText.plain(
                new PlotAccessReplies(ShippedMessages.load(), names()).removed(result, target, "plot1")));
    }

    /** The prefix comes first. */
    private static void assertEnds(String expected, String reply) {
        Assertions.assertTrue(reply.endsWith(expected), reply);
    }

    @Test
    void added_saysWhoWasLetIn() {
        AddResult added = new AddResult.Added();
        assertAdded("You have added Steve to region plot1.", added, STEVE);
        assertAdded("Added the permission group builders to plot1.", added, BUILDERS);
        assertAdded("Added everyone on the Police account to plot1.", added, POLICE);
        assertAdded("Added all staff of Acme Inc to plot1.", added, ACME);
        assertAdded("Added Acme Inc's Architect role to plot1.", added, ARCHITECTS);
    }

    @Test
    void notAdded_saysWhy() {
        assertAdded("Steve already has access to plot1.", new AddResult.AlreadyAdded(), STEVE);
        assertAdded("bus:\"Acme Inc/Architect\" already has access to plot1.", new AddResult.AlreadyAdded(), ARCHITECTS);
        assertAdded("Only players and groups can be added here: plot1 is not registered with Realty.",
                new AddResult.NotRegistered(), ACME);
    }

    @Test
    void aChangeRefusedInItsTurn_saysSo() {
        assertAdded("You do not have permission to add players to this region.", new AddResult.NotAllowed(), STEVE);
        assertRemoved("You do not have permission to remove players from this region!",
                new RemoveResult.NotAllowed(), STEVE);
    }

    @Test
    void anUnconfirmedRemoval_saysThatSomeMayKeepAccess() {
        assertRemoved("Removed bus:\"Acme Inc\" from plot1. Some of its people may keep access for now: "
                + "who they are could not be read.", new RemoveResult.RemovedUnconfirmed(), ACME);
    }

    @Test
    void removed_saysWhoWasTakenOut() {
        RemoveResult removed = new RemoveResult.Removed();
        assertRemoved("You have removed Steve from region plot1!", removed, STEVE);
        assertRemoved("Removed the permission group builders from plot1.", removed, BUILDERS);
        assertRemoved("Removed everyone on the Police account from plot1.", removed, POLICE);
        assertRemoved("Removed all staff of Acme Inc from plot1.", removed, ACME);
        assertRemoved("Removed Acme Inc's Architect role from plot1.", removed, ARCHITECTS);
    }

    @Test
    void notRemoved_saysWhy() {
        assertRemoved("grp:builders has no access to plot1 to remove.", new RemoveResult.NotFound(), BUILDERS);
        assertRemoved("Steve has access through bus:\"Acme Inc/Architect\". Remove that entry, or change their "
                + "role in the firm.",
                new RemoveResult.HeldThroughEntry(entry(5, AccountKind.BUSINESS, "Architect")), STEVE);
    }

    @Test
    void anEntryWhoseNameCannotBeFound_isWrittenByItsId() {
        staff = FirmStaff.NONE;
        Assertions.assertEquals("bus:#5/Architect", names().typed(entry(5, AccountKind.BUSINESS, "Architect")));
        Assertions.assertEquals("gov:#8", names().typed(entry(8, AccountKind.GOVERNMENT, "")));
        Assertions.assertEquals("gov:Police", names().typed(entry(7, AccountKind.GOVERNMENT, "")));
    }
}
