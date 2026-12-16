package io.github.md5sha256.realty.util;

import org.jetbrains.annotations.NotNull;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Values kept for a fixed time on a clock, for lookups that do I/O and are asked for again soon,
 * such as a name to show or a sender's tab suggestions. Safe to use from several threads.
 *
 * <p>A value is loaded outside any lock, because loading does I/O. Two threads that miss the same
 * key at once both load it, and the later value is kept. An expired entry is dropped when another
 * value is loaded, so that keys nobody asks for again do not accumulate.</p>
 *
 * @param <V> the value, which may be {@code null}: a {@code null} is kept like any other value
 */
public final class ExpiringCache<K, V> {

    private record Entry<V>(V value, @NotNull Instant expiresAt) {}

    private final Clock clock;
    private final Duration ttl;
    private final Map<K, Entry<V>> entries = new ConcurrentHashMap<>();

    public ExpiringCache(@NotNull Clock clock, @NotNull Duration ttl) {
        this.clock = clock;
        this.ttl = ttl;
    }

    /** @return the value kept for {@code key}, or the one {@code loader} gives, which is then kept */
    public V get(@NotNull K key, @NotNull Function<? super K, ? extends V> loader) {
        Instant now = clock.instant();
        Entry<V> entry = entries.get(key);
        if (entry != null && now.isBefore(entry.expiresAt())) {
            return entry.value();
        }
        entries.values().removeIf(old -> !now.isBefore(old.expiresAt()));
        V value = loader.apply(key);
        entries.put(key, new Entry<>(value, now.plus(ttl)));
        return value;
    }

    /** How many values are kept, expired or not. For tests. */
    int size() {
        return entries.size();
    }
}
