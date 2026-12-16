package devops.cs.ut.ee.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BoundedRetryTest {

    private final List<Long> sleeps = new ArrayList<>();

    private BoundedRetry retry(int attempts) {
        return new BoundedRetry(attempts, 100, 400, sleeps::add);
    }

    @Test
    void returnsResultWithoutSleepingWhenFirstAttemptSucceeds() throws Exception {
        var result = retry(3).call(() -> "ok", e -> true);

        assertEquals("ok", result);
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void retriesTransientFailureAndSucceeds() throws Exception {
        var calls = new AtomicInteger();

        var result = retry(3).call(() -> {
            if (calls.incrementAndGet() < 3) {
                throw new IOException("timeout");
            }
            return "ok";
        }, e -> e instanceof IOException);

        assertEquals("ok", result);
        assertEquals(3, calls.get());
        assertEquals(2, sleeps.size());
    }

    @Test
    void givesUpAfterMaxAttemptsAndRethrowsLastException() {
        var calls = new AtomicInteger();

        var thrown = assertThrows(IOException.class, () -> retry(3).call(() -> {
            calls.incrementAndGet();
            throw new IOException("always");
        }, e -> true));

        assertEquals("always", thrown.getMessage());
        assertEquals(3, calls.get());
        assertEquals(2, sleeps.size());
    }

    @Test
    void doesNotRetryWhenExceptionIsNotRetryable() {
        var calls = new AtomicInteger();

        assertThrows(IllegalStateException.class, () -> retry(3).call(() -> {
            calls.incrementAndGet();
            throw new IllegalStateException("permanent");
        }, e -> e instanceof IOException));

        assertEquals(1, calls.get());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void backoffIsJitteredAndNeverAboveTheCap() {
        var retry = retry(5);

        for (int attempt = 1; attempt <= 10; attempt++) {
            var delay = retry.delayBeforeNextAttempt(attempt);
            assertTrue(delay >= 0 && delay <= 400, "delay " + delay + " out of range");
        }
    }

    @Test
    void rejectsZeroAttempts() {
        assertThrows(IllegalArgumentException.class, () -> new BoundedRetry(0, 100, 400));
    }
}
