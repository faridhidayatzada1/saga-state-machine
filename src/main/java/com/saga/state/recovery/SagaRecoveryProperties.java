package com.saga.state.recovery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings of saga recovery ({@code saga.recovery.*}).
 *
 * @param enabled            whether the recovery job runs at all
 * @param interval           pause between the end of one recovery round and the start of the next
 * @param staleAfter         a transfer is considered stuck when it made no progress for this long; must
 *                           exceed the longest a live request can take
 * @param lease              how long a claimed transfer is hidden from other workers; should cover
 *                           processing a whole batch ({@code batchSize} x worst case of one transfer,
 *                           about 30s), and is also the longest recovery is delayed if the claiming
 *                           instance dies
 * @param batchSize          maximum number of transfers claimed at once
 * @param initialBackoff     delay after the first failed recovery attempt; doubles with every further one
 * @param maxBackoff         upper bound of that delay
 * @param alertAfterAttempts failed attempts after which a transfer is flagged for attention (retries go on)
 */
@ConfigurationProperties(prefix = "saga.recovery")
public record SagaRecoveryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue(SagaRecoveryProperties.DEFAULT_INTERVAL) Duration interval,
        @DefaultValue("60s") Duration staleAfter,
        @DefaultValue("5m") Duration lease,
        @DefaultValue("10") int batchSize,
        @DefaultValue("30s") Duration initialBackoff,
        @DefaultValue("15m") Duration maxBackoff,
        @DefaultValue("5") int alertAfterAttempts) {

    static final String DEFAULT_INTERVAL = "10s";

    public SagaRecoveryProperties {
        requirePositive(interval, "saga.recovery.interval");
        requirePositive(staleAfter, "saga.recovery.stale-after");
        requirePositive(lease, "saga.recovery.lease");
        requirePositive(initialBackoff, "saga.recovery.initial-backoff");
        requirePositive(maxBackoff, "saga.recovery.max-backoff");
        if (maxBackoff.compareTo(initialBackoff) < 0) {
            throw new IllegalArgumentException("saga.recovery.max-backoff must not be shorter than initial-backoff");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("saga.recovery.batch-size must be at least 1");
        }
        if (alertAfterAttempts < 1) {
            throw new IllegalArgumentException("saga.recovery.alert-after-attempts must be at least 1");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be a positive duration");
        }
    }
}
