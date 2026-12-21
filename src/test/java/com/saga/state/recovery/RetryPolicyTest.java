package com.saga.state.recovery;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetryPolicyTest {

    private final SagaRecoveryProperties properties = properties(Duration.ofSeconds(30), Duration.ofMinutes(15));
    private final RetryPolicy noJitter = new RetryPolicy(properties, () -> 0.0);

    @Test
    void delayDoublesUntilTheCap() {
        assertEquals(java.util.List.of(30L, 60L, 120L, 240L, 480L, 900L, 900L),
                IntStream.rangeClosed(1, 7).mapToObj(n -> noJitter.backoff(n).toSeconds()).toList());
    }

    @Test
    void stillCappedAfterAnyNumberOfAttempts() {
        assertEquals(Duration.ofMinutes(15), noJitter.backoff(Integer.MAX_VALUE));
    }

    @Test
    void jitterOnlyShortensTheDelayAndByAtMostTwentyPercent() {
        RetryPolicy maxJitter = new RetryPolicy(properties, () -> 0.999999);
        RetryPolicy real = new RetryPolicy(properties);

        assertTrue(maxJitter.backoff(1).compareTo(Duration.ofSeconds(24)) >= 0);
        assertTrue(maxJitter.backoff(1).compareTo(Duration.ofSeconds(30)) < 0);
        for (int i = 0; i < 1_000; i++) {
            Duration delay = real.backoff(100);
            assertTrue(delay.compareTo(Duration.ofMinutes(12)) >= 0 && delay.compareTo(Duration.ofMinutes(15)) <= 0,
                    delay.toString());
        }
    }

    @Test
    void asksForAttentionFromTheConfiguredAttemptOn() {
        assertFalse(noJitter.needsAttention(4));
        assertTrue(noJitter.needsAttention(5));
        assertTrue(noJitter.needsAttention(500));
    }

    @Test
    void rejectsNonsense() {
        assertThrows(IllegalArgumentException.class, () -> noJitter.backoff(0));
        assertThrows(IllegalArgumentException.class, () -> noJitter.needsAttention(0));
        assertThrows(IllegalArgumentException.class,
                () -> properties(Duration.ofMinutes(1), Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,
                () -> properties(Duration.ZERO, Duration.ofSeconds(1)));
    }

    private static SagaRecoveryProperties properties(Duration initial, Duration max) {
        return new SagaRecoveryProperties(true, Duration.ofSeconds(10), Duration.ofMinutes(1), Duration.ofMinutes(5), 10, initial, max, 5);
    }
}
