package com.saga.state.recovery;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * When to try a failed saga again, and when to raise the alarm.
 * <p>
 * Capped exponential backoff with jitter. There is deliberately no "give up": an unfinished saga may
 * have money in flight, so it is retried for as long as it takes and only flagged for a human.
 * <p>
 * Jitter only shortens a delay (by up to {@value #JITTER}), so {@code max-backoff} is a true upper
 * bound, while transfers that failed together (bank outage) do not all come back at the same instant.
 */
@Component
public class RetryPolicy {

    static final double JITTER = 0.2;

    private final SagaRecoveryProperties properties;
    private final DoubleSupplier random;

    @Autowired
    public RetryPolicy(SagaRecoveryProperties properties) {
        this(properties, () -> ThreadLocalRandom.current().nextDouble());
    }

    /** @param random source of values in {@code [0, 1)} */
    RetryPolicy(SagaRecoveryProperties properties, DoubleSupplier random) {
        this.properties = properties;
        this.random = random;
    }

    /** @param attempts failed attempts so far, including the one that just happened (at least 1) */
    public Duration backoff(int attempts) {
        requireAtLeastOne(attempts);
        Duration max = properties.maxBackoff();
        Duration delay = properties.initialBackoff();
        // Stops at the cap, so it stays cheap and cannot overflow however large attempts grows.
        for (int i = 1; i < attempts && delay.compareTo(max) < 0; i++) {
            delay = delay.multipliedBy(2);
        }
        if (delay.compareTo(max) > 0) {
            delay = max;
        }
        long millis = delay.toMillis();
        return Duration.ofMillis(millis - (long) (millis * JITTER * random.getAsDouble()));
    }

    public boolean needsAttention(int attempts) {
        requireAtLeastOne(attempts);
        return attempts >= properties.alertAfterAttempts();
    }

    private static void requireAtLeastOne(int attempts) {
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1, was " + attempts);
        }
    }
}
