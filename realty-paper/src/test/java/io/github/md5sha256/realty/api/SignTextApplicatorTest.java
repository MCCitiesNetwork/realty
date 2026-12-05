package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.Database;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Writing sign text: an unchanged sign is not rewritten, and nothing touches a block whose chunk
 * is not loaded.
 */
class SignTextApplicatorTest {

    private Sign sign;
    private SignSide front;

    @BeforeEach
    void setUp() {
        sign = Mockito.mock(Sign.class);
        front = Mockito.mock(SignSide.class);
        Mockito.when(sign.getSide(Side.FRONT)).thenReturn(front);
    }

    private void signReads(Component... lines) {
        for (int i = 0; i < 4; i++) {
            Mockito.when(front.line(i)).thenReturn(i < lines.length ? lines[i] : Component.empty());
        }
    }

    private static RegionProfileService.ResolvedSignProfile profile(Component... lines) {
        return new RegionProfileService.ResolvedSignProfile(List.of(lines), List.of(), List.of());
    }

    @Test
    void anUnchangedSignIsNotUpdated() {
        signReads(Component.text("For sale", NamedTextColor.GREEN), Component.text("plot"));

        SignTextApplicator.applyLines(sign,
                profile(Component.text("For sale", NamedTextColor.GREEN), Component.text("plot")));

        Mockito.verify(sign, Mockito.never()).update();
        Mockito.verify(front, Mockito.never()).line(ArgumentMatchers.anyInt(), ArgumentMatchers.any());
    }

    @Test
    void aSignWithOneChangedLineIsRewrittenOnce() {
        signReads(Component.text("For sale"), Component.text("plot"));

        SignTextApplicator.applyLines(sign, profile(Component.text("Sold"), Component.text("plot")));

        Mockito.verify(front).line(0, Component.text("Sold"));
        Mockito.verify(sign, Mockito.times(1)).update();
    }

    @Test
    void aSignWhoseOnlyChangeIsColourIsRewritten() {
        signReads(Component.text("For sale", NamedTextColor.GREEN));

        SignTextApplicator.applyLines(sign, profile(Component.text("For sale", NamedTextColor.RED)));

        Mockito.verify(sign).update();
    }

    @Test
    void aSignLosingALineIsRewritten() {
        signReads(Component.text("For sale"), Component.text("plot"));

        SignTextApplicator.applyLines(sign, profile(Component.text("For sale")));

        Mockito.verify(front).line(1, Component.empty());
        Mockito.verify(sign).update();
    }

    @Test
    void clearingABlankSignDoesNotUpdateIt() {
        signReads();

        SignTextApplicator.clearLines(sign);

        Mockito.verify(sign, Mockito.never()).update();
    }

    @Test
    void clearingASignWithTextUpdatesIt() {
        signReads(Component.text("For sale"));

        SignTextApplicator.clearLines(sign);

        Mockito.verify(front).line(0, Component.empty());
        Mockito.verify(sign).update();
    }

    @Test
    void applySignTextLeavesASignInAnUnloadedChunkAlone() {
        World world = Mockito.mock(World.class);
        Mockito.when(world.isChunkLoaded(-1, 2)).thenReturn(false);
        SignTextApplicator applicator = new SignTextApplicator(
                new RegionProfileService(Logger.getLogger("test")), Mockito.mock(RealtyBackend.class),
                Mockito.mock(Database.class), new SignCache(), Logger.getLogger("test"));

        boolean stillASign = applicator.applySignText(world, -1, 64, 40, "plot", RegionState.FOR_SALE, Map.of());

        Mockito.verify(world, Mockito.never()).getBlockAt(ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt(),
                ArgumentMatchers.anyInt());
        Assertions.assertTrue(stillASign, "an unloaded sign is not reported as gone");
    }

    @Test
    void applySignTextReportsALoadedBlockThatIsNoLongerASign() {
        World world = Mockito.mock(World.class);
        Mockito.when(world.isChunkLoaded(0, 0)).thenReturn(true);
        Block block = Mockito.mock(Block.class);
        Mockito.when(world.getBlockAt(1, 64, 1)).thenReturn(block);
        Mockito.when(block.getState(false)).thenReturn(Mockito.mock(BlockState.class));
        SignTextApplicator applicator = new SignTextApplicator(
                new RegionProfileService(Logger.getLogger("test")), Mockito.mock(RealtyBackend.class),
                Mockito.mock(Database.class), new SignCache(), Logger.getLogger("test"));

        Assertions.assertFalse(applicator.applySignText(world, 1, 64, 1, "plot", RegionState.FOR_SALE, Map.of()));
    }
}
