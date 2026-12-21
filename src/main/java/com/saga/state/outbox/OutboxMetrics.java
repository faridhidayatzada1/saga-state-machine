package com.saga.state.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Health of event publishing, readable under {@code /actuator/metrics}:
 * <ul>
 *   <li>{@code saga.outbox.pending}: events not yet published;</li>
 *   <li>{@code saga.outbox.oldest.age}: seconds the oldest of them has been waiting. <b>The one to alert
 *       on</b>: a large backlog that drains is fine, a single stuck event is not;</li>
 *   <li>{@code saga.outbox.publish{outcome}}: attempts of this instance.</li>
 * </ul>
 * The gauges read the database, so every instance reports the same totals (do not sum them).
 */
@Component
@RequiredArgsConstructor
public class OutboxMetrics implements MeterBinder {

    private final OutboxEventRepository outboxEventRepository;
    private final Clock clock;

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("saga.outbox.pending", outboxEventRepository::countByPublishedAtIsNull)
                .description("Events waiting to be published")
                .strongReference(true)
                .register(registry);
        Gauge.builder("saga.outbox.oldest.age", this::oldestAgeSeconds)
                .description("Waiting time of the oldest unpublished event")
                .baseUnit("seconds")
                .strongReference(true)
                .register(registry);
        // Registered up front so that they read 0, not "missing", before the first attempt.
        publishCounter(registry, "published");
        publishCounter(registry, "failed");
    }

    static Counter publishCounter(MeterRegistry registry, String outcome) {
        return Counter.builder("saga.outbox.publish")
                .description("Publishing attempts by result")
                .tag("outcome", outcome)
                .register(registry);
    }

    private double oldestAgeSeconds() {
        Instant oldest = outboxEventRepository.oldestUnpublished();
        return oldest == null ? 0 : Duration.between(oldest, clock.instant()).toMillis() / 1000.0;
    }
}
