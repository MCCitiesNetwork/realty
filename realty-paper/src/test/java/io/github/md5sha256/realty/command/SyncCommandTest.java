package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.access.PlotAccessSync;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

class SyncCommandTest {

    @Test
    void theReply_givesTheCountsAndEachProblem() {
        List<String> lines = SyncCommand.replies(ShippedMessages.load(),
                        new PlotAccessSync.SyncReport(12, 3, Set.of("The firm Acme was disbanded")))
                .stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();

        Assertions.assertEquals(2, lines.size());
        Assertions.assertTrue(lines.get(0).contains("Checked 12 plots and changed 3."), lines.get(0));
        Assertions.assertTrue(lines.get(1).contains("The firm Acme was disbanded. Where people could not be read"), lines.get(1));
    }
}
