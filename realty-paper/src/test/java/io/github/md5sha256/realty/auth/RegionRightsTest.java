package io.github.md5sha256.realty.auth;

import com.google.common.util.concurrent.MoreExecutors;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.RegionRights.Tier;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.settings.AccountManagers;
import io.github.md5sha256.realty.settings.Settings;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.AccountMember;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

class RegionRightsTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final Party GOV = Party.account(1, AccountKind.GOVERNMENT);
    private static final Party FIRM = Party.account(7, AccountKind.BUSINESS);

    private final UUID playerId = UUID.randomUUID();
    private TreasuryApi treasury;
    private RealtyBackend backend;
    private Player player;
    private WorldGuardRegion region;
    private RegionRights rights;

    @BeforeEach
    void setUp() {
        treasury = Mockito.mock(TreasuryApi.class);
        backend = Mockito.mock(RealtyBackend.class);
        player = Mockito.mock(Player.class);
        Mockito.when(player.getUniqueId()).thenReturn(playerId);
        World world = Mockito.mock(World.class);
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        region = new WorldGuardRegion(new ProtectedCuboidRegion("plot", BlockVector3.ZERO, BlockVector3.ONE), world);
        ActorContexts actors = new ActorContexts(treasury, null,
                new AtomicReference<>(new Settings(null, null, null, null, new SimpleDateFormat("yyyy"),
                        0, 0, 0, 0, List.of(), null, 0, 0, 0, 0, AccountManagers.MEMBERS, 300)), backend);
        rights = new RegionRights(actors, backend, new ExecutorState(Runnable::run,
                MoreExecutors.newDirectExecutorService(), MoreExecutors.newDirectExecutorService()));
    }

    private void heldBy(Party titleHolder) {
        Mockito.when(backend.getFreeholdContract("plot", WORLD_ID))
                .thenReturn(new FreeholdContractEntity(1, GOV, titleHolder, null, false));
    }

    private AccountMember row() {
        return new AccountMember(7, playerId, playerId, Instant.EPOCH);
    }

    private boolean may(boolean ownsInWorldGuard, Tier tier) {
        return rights.may(player, region, ownsInWorldGuard, tier).join();
    }

    @Test
    void member_managesButDoesNotDispose() {
        heldBy(FIRM);
        Mockito.when(treasury.getMembers(7)).thenReturn(List.of(row()));

        Assertions.assertTrue(may(true, Tier.MANAGE));
        Assertions.assertFalse(may(true, Tier.DISPOSE));
    }

    @Test
    void authorizer_managesAndDisposes() {
        heldBy(FIRM);
        Mockito.when(treasury.getAuthorizers(7)).thenReturn(List.of(row()));

        Assertions.assertTrue(may(false, Tier.MANAGE));
        Assertions.assertTrue(may(false, Tier.DISPOSE));
    }

    @Test
    void worldGuardOwner_whoIsNotOfTheHoldingAccount_isRefused() {
        heldBy(FIRM);

        Assertions.assertFalse(may(true, Tier.MANAGE));
        Assertions.assertFalse(may(true, Tier.DISPOSE));
    }

    @Test
    void playerTitleholder_mayDoBoth_andAnotherPlayerNeither() {
        heldBy(Party.personal(playerId));
        Assertions.assertTrue(may(false, Tier.MANAGE));
        Assertions.assertTrue(may(false, Tier.DISPOSE));

        heldBy(Party.personal(UUID.randomUUID()));
        Assertions.assertFalse(may(true, Tier.MANAGE));
        Assertions.assertFalse(may(true, Tier.DISPOSE));
    }

    @Test
    void regionWithoutATitleholder_isDecidedByWorldGuard() {
        // A lease or an unregistered region has no freehold contract at all.
        for (Tier tier : Tier.values()) {
            Assertions.assertTrue(may(true, tier));
            Assertions.assertFalse(may(false, tier));
        }
        heldBy(null);
        for (Tier tier : Tier.values()) {
            Assertions.assertTrue(may(true, tier));
            Assertions.assertFalse(may(false, tier));
        }
    }
}
