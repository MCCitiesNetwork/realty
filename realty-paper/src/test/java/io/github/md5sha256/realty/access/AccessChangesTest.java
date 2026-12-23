package io.github.md5sha256.realty.access;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

class AccessChangesTest {

    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();

    @Test
    void nothingDiffers_changesNothing() {
        Assertions.assertTrue(AccessChanges.members(Set.of(STEVE), Set.of(STEVE), Set.of(STEVE)).isEmpty());
    }

    @Test
    void aNewEmployee_isAddedAndRecorded() {
        Assertions.assertEquals(new AccessChanges(Set.of(STEVE), Set.of(), Set.of()),
                AccessChanges.members(Set.of(STEVE), Set.of(), Set.of()));
    }

    @Test
    void aPlayerAddedByName_isNotRecorded_soLosingTheRoleKeepsThem() {
        Assertions.assertTrue(AccessChanges.members(Set.of(STEVE), Set.of(STEVE), Set.of()).isEmpty());
        Assertions.assertTrue(AccessChanges.members(Set.of(), Set.of(STEVE), Set.of()).isEmpty());
    }

    @Test
    void aLostRole_removesOnlyTheRecordedMember() {
        Assertions.assertEquals(new AccessChanges(Set.of(), Set.of(STEVE), Set.of(STEVE)),
                AccessChanges.members(Set.of(), Set.of(STEVE, ANNA), Set.of(STEVE)));
    }

    @Test
    void aRecordedMemberAlreadyGone_isForgotten() {
        Assertions.assertEquals(new AccessChanges(Set.of(), Set.of(), Set.of(STEVE)),
                AccessChanges.members(Set.of(), Set.of(), Set.of(STEVE)));
    }

    @Test
    void aRecordedMemberTakenOutByHand_isAddedAgain() {
        Assertions.assertEquals(new AccessChanges(Set.of(STEVE), Set.of(), Set.of()),
                AccessChanges.members(Set.of(STEVE), Set.of(), Set.of(STEVE)));
    }
}
