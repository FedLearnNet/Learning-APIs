package bio.cosy.feddb.core.helper;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PendingRequestsTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-15T10:00:00Z"));
    private final PendingRequests<Long> pending = new PendingRequests<>(Duration.ofMinutes(10), now::get);

    private void later(Duration duration) {
        now.set(now.get().plus(duration));
    }

    @Test
    void anAnsweredRequestIsRemoved() {
        pending.put("r1", 1L);

        assertEquals(Optional.of(1L), pending.remove("r1"));
        assertEquals(Optional.empty(), pending.get("r1"));
    }

    @Test
    void aRequestNobodyAnsweredIsDroppedOnceTheNextOneArrivesAfterItsTimeToLive() {
        pending.put("old", 1L);
        later(Duration.ofMinutes(11));

        pending.put("new", 2L);

        assertEquals(Optional.empty(), pending.get("old"));
        assertEquals(Optional.of(2L), pending.get("new"));
        assertEquals(1, pending.size());
    }

    @Test
    void aRecentRequestIsKept() {
        pending.put("recent", 1L);
        later(Duration.ofMinutes(9));

        pending.put("new", 2L);

        assertEquals(Optional.of(1L), pending.get("recent"));
    }
}
