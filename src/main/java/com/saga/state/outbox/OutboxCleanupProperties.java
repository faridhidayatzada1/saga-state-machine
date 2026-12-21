package com.saga.state.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Removal of already published events ({@code outbox.cleanup.*}).
 *
 * @param retention how long a published event is kept, for troubleshooting and manual replay
 * @param interval  pause between two cleanups
 * @param batchSize rows deleted per transaction, to keep locks and transactions short
 */
@ConfigurationProperties(prefix = "outbox.cleanup")
public record OutboxCleanupProperties(
        @DefaultValue("7d") Duration retention,
        @DefaultValue(OutboxCleanupProperties.DEFAULT_INTERVAL) Duration interval,
        @DefaultValue("1000") int batchSize) {

    static final String DEFAULT_INTERVAL = "1h";

    public OutboxCleanupProperties {
        if (retention == null || retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("outbox.cleanup.retention must be a positive duration");
        }
        if (interval == null || interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("outbox.cleanup.interval must be a positive duration");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("outbox.cleanup.batch-size must be at least 1");
        }
    }
}
