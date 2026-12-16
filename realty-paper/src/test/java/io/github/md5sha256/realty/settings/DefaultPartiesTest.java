package io.github.md5sha256.realty.settings;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.command.util.PartyName;
import io.github.md5sha256.realty.command.util.PartyPlaceholders;
import io.github.md5sha256.realty.command.util.PartyType;
import io.github.md5sha256.realty.command.util.PartyResolver;
import io.github.md5sha256.realty.localisation.MessageKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefaultPartiesTest {

    private static final Party GOV = Party.account(7, AccountKind.GOVERNMENT);
    private static final PartySetting GOV_SETTING = new PartySetting("GovSecurity", null, PartyType.GOVERNMENT);

    @Mock
    private PartyResolver resolver;

    private static Settings settings(PartySetting authority, PartySetting landlord, PartySetting titleholder) {
        return settings(authority, landlord, titleholder, null);
    }

    private static Settings settings(PartySetting authority, PartySetting landlord, PartySetting titleholder,
                                     PartySetting escrow) {
        return new Settings(authority, landlord, titleholder, escrow, new SimpleDateFormat("yyyy"),
                0, 0, 0, 0, List.of(), null, 0, 0, 0, 0, null);
    }

    private void govResolves() {
        when(resolver.resolve(new PartyName(PartyType.GOVERNMENT, "GovSecurity", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV));
    }

    @Test
    void everythingResolves_noErrors() {
        govResolves();
        UUID steve = UUID.randomUUID();
        when(resolver.resolve(new PartyName(null, "Steve", null), PartyType.PLAYERS, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(Party.personal(steve)));

        DefaultParties parties = DefaultParties.resolve(
                settings(GOV_SETTING, GOV_SETTING, new PartySetting("Steve", null, null)), resolver);

        assertEquals(GOV, parties.freeholdAuthority());
        assertEquals(GOV, parties.leaseholdLandlord());
        assertEquals(steve, parties.freeholdTitleholder());
        assertFalse(parties.freeholdTitleholderUnresolved());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void unknownAccount_isNullAndReported() {
        govResolves();
        when(resolver.resolve(new PartyName(PartyType.GOVERNMENT, "Nowhere", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, "Nowhere"));

        DefaultParties parties = DefaultParties.resolve(
                settings(GOV_SETTING, new PartySetting("Nowhere", null, PartyType.GOVERNMENT), null), resolver);

        assertEquals(GOV, parties.freeholdAuthority());
        assertNull(parties.leaseholdLandlord());
        assertEquals(1, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("default-leasehold-landlord"));
    }

    @Test
    void playerByUuid_needsNoLookup() {
        UUID steve = UUID.randomUUID();
        PartySetting byUuid = new PartySetting(null, steve, null);

        DefaultParties parties = DefaultParties.resolve(settings(byUuid, byUuid, byUuid), resolver);

        assertEquals(Party.personal(steve), parties.freeholdAuthority());
        assertEquals(Party.personal(steve), parties.leaseholdLandlord());
        assertEquals(steve, parties.freeholdTitleholder());
        assertTrue(parties.errors().isEmpty());
        verifyNoInteractions(resolver);
    }

    private void govIsNotAPlayer() {
        when(resolver.resolve(new PartyName(PartyType.GOVERNMENT, "GovSecurity", null), PartyType.PLAYERS, null))
                .thenReturn(new PartyResolver.Resolution.Refused(MessageKeys.PARTY_NOT_ACCEPTED, "GovSecurity",
                        Map.of(PartyPlaceholders.TYPES, "plr:")));
    }

    @Test
    void titleholderWithAType_isAnError() {
        govResolves();
        govIsNotAPlayer();

        DefaultParties parties = DefaultParties.resolve(settings(GOV_SETTING, GOV_SETTING, GOV_SETTING), resolver);

        assertNull(parties.freeholdTitleholder());
        assertTrue(parties.freeholdTitleholderUnresolved());
        assertEquals(1, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("default-freehold-titleholder"));
        assertTrue(parties.errors().getFirst().contains("(party.not-accepted); types: plr:"), parties.errors().getFirst());
    }

    @Test
    void missingTitleholder_isNotAnError() {
        govResolves();

        DefaultParties parties = DefaultParties.resolve(settings(GOV_SETTING, GOV_SETTING, null), resolver);

        assertNull(parties.freeholdTitleholder());
        assertFalse(parties.freeholdTitleholderUnresolved());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void unknownTitleholder_isUnresolvedNotAbsent() {
        govResolves();
        when(resolver.resolve(new PartyName(null, "Nobody", null), PartyType.PLAYERS, null))
                .thenReturn(new PartyResolver.Resolution.Refused(MessageKeys.PARTY_PLAYER_NOT_FOUND, "Nobody"));

        DefaultParties parties = DefaultParties.resolve(
                settings(GOV_SETTING, GOV_SETTING, new PartySetting("Nobody", null, null)), resolver);

        assertNull(parties.freeholdTitleholder());
        assertTrue(parties.freeholdTitleholderUnresolved());
        assertEquals(1, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("default-freehold-titleholder"));
    }

    @Test
    void beforeTheFirstResolve_theTitleholderIsUnresolved() {
        assertTrue(DefaultParties.unresolved().freeholdTitleholderUnresolved());
    }

    @Test
    void missingAuthority_isReported() {
        govResolves();

        DefaultParties parties = DefaultParties.resolve(settings(null, GOV_SETTING, null), resolver);

        assertNull(parties.freeholdAuthority());
        assertEquals(1, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("default-freehold-authority"));
    }

    @Test
    void businessByName_isLookedUp() {
        Party acme = Party.account(9, AccountKind.BUSINESS);
        when(resolver.resolve(new PartyName(PartyType.BUSINESS, "Acme Inc.", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(acme));
        PartySetting business = new PartySetting("Acme Inc.", null, PartyType.BUSINESS);

        DefaultParties parties = DefaultParties.resolve(settings(business, business, null), resolver);

        assertEquals(acme, parties.freeholdAuthority());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void systemAccountByName_isResolvedAsTheConsole() {
        PartySetting system = new PartySetting("Mint", null, PartyType.SYSTEM);
        when(resolver.resolve(new PartyName(PartyType.SYSTEM, "Mint", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Refused(MessageKeys.PARTY_CONSOLE_NEEDS_ID, "Mint",
                        Map.of(PartyPlaceholders.TYPE, "system")));

        DefaultParties parties = DefaultParties.resolve(settings(system, system, null), resolver);

        assertNull(parties.freeholdAuthority());
        assertNull(parties.leaseholdLandlord());
        assertEquals(2, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("party.console-needs-id"), parties.errors().getFirst());
    }

    @Test
    void untypedId_resolvesAnyAccount() {
        when(resolver.resolve(new PartyName(null, null, 12), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV));
        PartySetting byId = new PartySetting("#12", null, null);

        DefaultParties parties = DefaultParties.resolve(settings(byId, byId, null), resolver);

        assertEquals(GOV, parties.leaseholdLandlord());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void untypedName_isLookedUpAsEveryType() {
        when(resolver.resolve(new PartyName(null, "GovSecurity", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(GOV));
        PartySetting untyped = new PartySetting("GovSecurity", null, null);

        DefaultParties parties = DefaultParties.resolve(settings(untyped, untyped, null), resolver);

        assertEquals(GOV, parties.freeholdAuthority());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void typePlayer_isAcceptedForEveryRole() {
        UUID steve = UUID.randomUUID();
        when(resolver.resolve(new PartyName(PartyType.PLAYER, "Steve", null), PartyType.ALL, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(Party.personal(steve)));
        when(resolver.resolve(new PartyName(PartyType.PLAYER, "Steve", null), PartyType.PLAYERS, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(Party.personal(steve)));
        PartySetting player = new PartySetting("Steve", null, PartyType.PLAYER);

        DefaultParties parties = DefaultParties.resolve(settings(player, player, player, player), resolver);

        assertEquals(Party.personal(steve), parties.freeholdAuthority());
        assertEquals(steve, parties.freeholdTitleholder());
        assertEquals(steve, parties.escrow());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void typePlayerWithAUuid_needsNoLookup() {
        UUID steve = UUID.randomUUID();
        PartySetting byUuid = new PartySetting(null, steve, PartyType.PLAYER);

        DefaultParties parties = DefaultParties.resolve(settings(byUuid, byUuid, byUuid), resolver);

        assertEquals(steve, parties.freeholdTitleholder());
        assertTrue(parties.errors().isEmpty());
        verifyNoInteractions(resolver);
    }

    @Test
    void anUnparsableName_isReportedWithoutALookup() {
        PartySetting bad = new PartySetting("x:foo", null, null);

        DefaultParties parties = DefaultParties.resolve(settings(bad, bad, null), resolver);

        assertNull(parties.freeholdAuthority());
        assertEquals(2, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("default-freehold-authority"), parties.errors().toString());
        assertTrue(parties.errors().getFirst().contains("party.unknown-prefix"), parties.errors().toString());
        verifyNoInteractions(resolver);
    }

    @Test
    void escrow_resolvesToAPlayer() {
        govResolves();
        UUID banker = UUID.randomUUID();
        when(resolver.resolve(new PartyName(null, "Banker", null), PartyType.PLAYERS, null))
                .thenReturn(new PartyResolver.Resolution.Resolved(Party.personal(banker)));

        DefaultParties parties = DefaultParties.resolve(
                settings(GOV_SETTING, GOV_SETTING, null, new PartySetting("Banker", null, null)), resolver);

        assertEquals(banker, parties.escrow());
        assertTrue(parties.errors().isEmpty());
    }

    @Test
    void escrowWithAType_isAnError() {
        govResolves();
        govIsNotAPlayer();

        DefaultParties parties = DefaultParties.resolve(settings(GOV_SETTING, GOV_SETTING, null, GOV_SETTING), resolver);

        assertNull(parties.escrow());
        assertEquals(1, parties.errors().size());
        assertTrue(parties.errors().getFirst().contains("escrow"));
    }

    @Test
    void missingEscrow_isNotAnError() {
        govResolves();

        DefaultParties parties = DefaultParties.resolve(settings(GOV_SETTING, GOV_SETTING, null), resolver);

        assertNull(parties.escrow());
        assertTrue(parties.errors().isEmpty());
    }
}
