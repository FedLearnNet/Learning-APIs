package bio.cosy.feddb.core.helper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Requests waiting for an answer, by request id. An entry whose answer never comes - the side that should answer
 * went away - is dropped once it is older than the time to live, so the map cannot grow for the lifetime of the
 * server. Expired entries are swept whenever a new request is added: no scheduler needed.
 */
public class PendingRequests<V> {

    private record Entry<V>(V value, Instant since) {
    }

    private final Map<String, Entry<V>> entries = new ConcurrentHashMap<>();
    private final Duration timeToLive;
    private final Supplier<Instant> clock;

    public PendingRequests(Duration timeToLive) {
        this(timeToLive, Instant::now);
    }

    public PendingRequests(Duration timeToLive, Supplier<Instant> clock) {
        this.timeToLive = timeToLive;
        this.clock = clock;
    }

    public void put(String requestId, V value) {
        Instant now = clock.get();
        Instant oldest = now.minus(timeToLive);
        entries.values().removeIf(entry -> entry.since().isBefore(oldest));
        entries.put(requestId, new Entry<>(value, now));
    }

    public Optional<V> get(String requestId) {
        return Optional.ofNullable(entries.get(requestId)).map(Entry::value);
    }

    public Optional<V> remove(String requestId) {
        return Optional.ofNullable(entries.remove(requestId)).map(Entry::value);
    }

    public int size() {
        return entries.size();
    }
}
