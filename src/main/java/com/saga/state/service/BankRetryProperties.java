package com.saga.state.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Immediate retries of one bank call ({@code bank.api.retry.*}), for blips that pass within moments.
 * Longer outages are the job of saga recovery.
 * <p>
 * These values bound how long a live request can run, which must stay below
 * {@code saga.recovery.stale-after}: with the defaults one call takes at most about 10s and a saga of
 * three calls about 30s.
 *
 * @param maxAttempts  total number of calls, the first one included; {@code 1} switches retrying off
 * @param initialDelay pause before the first retry
 * @param multiplier   factor applied to the pause after every retry
 * @param maxDelay     upper bound of the pause
 * @param jitter       random variation of the pause, so that callers do not retry in step
 */
@ConfigurationProperties(prefix = "bank.api.retry")
public record BankRetryProperties(
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("200ms") Duration initialDelay,
        @DefaultValue("2") double multiplier,
        @DefaultValue("2s") Duration maxDelay,
        @DefaultValue("100ms") Duration jitter) {

    public BankRetryProperties {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("bank.api.retry.max-attempts must be at least 1");
        }
        if (initialDelay == null || initialDelay.isZero() || initialDelay.isNegative()) {
            throw new IllegalArgumentException("bank.api.retry.initial-delay must be a positive duration");
        }
        if (multiplier < 1) {
            throw new IllegalArgumentException("bank.api.retry.multiplier must be at least 1");
        }
        if (maxDelay == null || maxDelay.compareTo(initialDelay) < 0) {
            throw new IllegalArgumentException("bank.api.retry.max-delay must not be shorter than initial-delay");
        }
        if (jitter == null || jitter.isNegative()) {
            throw new IllegalArgumentException("bank.api.retry.jitter must not be negative");
        }
    }

    public static BankRetryProperties disabled() {
        return new BankRetryProperties(1, Duration.ofMillis(1), 1, Duration.ofMillis(1), Duration.ZERO);
    }
}
