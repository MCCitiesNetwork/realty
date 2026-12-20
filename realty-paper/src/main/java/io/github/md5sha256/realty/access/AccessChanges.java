package io.github.md5sha256.realty.access;

import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * What to change so that a region's members match its entries.
 *
 * @param add    to add to WorldGuard and record
 * @param remove to take out of WorldGuard
 * @param forget records to delete
 */
public record AccessChanges(@NotNull Set<UUID> add, @NotNull Set<UUID> remove, @NotNull Set<UUID> forget) {

    /**
     * @param wanted   everyone the entries let in
     * @param current  WorldGuard's member players
     * @param recorded the members Realty added because of an entry
     */
    public static @NotNull AccessChanges members(@NotNull Set<UUID> wanted, @NotNull Set<UUID> current,
                                                 @NotNull Set<UUID> recorded) {
        Set<UUID> add = new HashSet<>(wanted);
        add.removeAll(current);
        Set<UUID> forget = new HashSet<>(recorded);
        forget.removeAll(wanted);
        Set<UUID> remove = new HashSet<>(forget);
        remove.retainAll(current);
        return new AccessChanges(Set.copyOf(add), Set.copyOf(remove), Set.copyOf(forget));
    }

    public boolean isEmpty() {
        return this.add.isEmpty() && this.remove.isEmpty() && this.forget.isEmpty();
    }
}
