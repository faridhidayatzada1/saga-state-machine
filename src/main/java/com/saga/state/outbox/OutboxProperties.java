package com.saga.state.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings of outbox publishing ({@code outbox.*}).
 *
 * @param enabled        whether this instance publishes (events are written to the outbox regardless)
 * @param interval       pause between two publishing rounds
 * @param batchSize      maximum number of events claimed at once
 * @param lease          how long claimed events are hidden from other workers; must cover publishing a
 *                       whole batch, and is also the longest publishing is delayed if the claiming
 *                       instance dies
 * @param topic          Kafka topic of transfer events
 * @param sendTimeout    how long a batch waits for the broker's acknowledgements
 * @param initialBackoff delay after the first failed attempt of an event; doubles with every further one
 * @param maxBackoff     upper bound of that delay
 */
@ConfigurationProperties(prefix = "outbox")
public record OutboxProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue(OutboxProperties.DEFAULT_INTERVAL) Duration interval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("1m") Duration lease,
        @DefaultValue("saga.transfer-events") String topic,
        @DefaultValue("15s") Duration sendTimeout,
        @DefaultValue("1s") Duration initialBackoff,
        @DefaultValue("1m") Duration maxBackoff) {

    static final String DEFAULT_INTERVAL = "500ms";

    public OutboxProperties {
        requirePositive(interval, "outbox.interval");
        requirePositive(lease, "outbox.lease");
        requirePositive(sendTimeout, "outbox.send-timeout");
        requirePositive(initialBackoff, "outbox.initial-backoff");
        requirePositive(maxBackoff, "outbox.max-backoff");
        if (batchSize < 1) {
            throw new IllegalArgumentException("outbox.batch-size must be at least 1");
        }
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("outbox.topic is required");
        }
        if (lease.compareTo(sendTimeout) <= 0) {
            throw new IllegalArgumentException("outbox.lease must be longer than outbox.send-timeout");
        }
        if (maxBackoff.compareTo(initialBackoff) < 0) {
            throw new IllegalArgumentException("outbox.max-backoff must not be shorter than initial-backoff");
        }
    }

    /** Capped exponential delay before the next try of an event that has failed {@code attempts} times. */
    Duration backoff(int attempts) {
        Duration delay = initialBackoff;
        for (int i = 1; i < attempts && delay.compareTo(maxBackoff) < 0; i++) {
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(maxBackoff) > 0 ? maxBackoff : delay;
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be a positive duration");
        }
    }
}
