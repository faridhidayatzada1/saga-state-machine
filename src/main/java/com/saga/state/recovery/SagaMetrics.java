package com.saga.state.recovery;

import com.saga.state.repository.TransferRepository;
import com.saga.state.service.TransferStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Locale;

/**
 * Health of the sagas, readable under {@code /actuator/metrics}:
 * <ul>
 *   <li>{@code saga.transfers.stuck{status}}: unfinished transfers without progress for
 *       {@code stale-after}. A value that stays above zero means recovery is not keeping up.</li>
 *   <li>{@code saga.transfers.attention}: unresolved transfers flagged for a human. Alert on it.</li>
 *   <li>{@code saga.recovery.transfers{outcome}}: what recovery attempts of this instance led to.</li>
 * </ul>
 * The gauges read the database, so every instance reports the same totals (do not sum them), also
 * when its own recovery job is disabled.
 */
@Component
@RequiredArgsConstructor
public class SagaMetrics implements MeterBinder {

    static final String STUCK = "saga.transfers.stuck";
    static final String ATTENTION = "saga.transfers.attention";
    static final String OUTCOMES = "saga.recovery.transfers";

    private final TransferRepository transferRepository;
    private final SagaRecoveryProperties properties;
    private final Clock clock;

    @Override
    public void bindTo(MeterRegistry registry) {
        for (TransferStatus status : TransferStatus.nonTerminal()) {
            Gauge.builder(STUCK, () -> transferRepository.countByTransferStatusAndUpdatedAtBefore(
                            status, clock.instant().minus(properties.staleAfter())))
                    .description("Unfinished transfers without recent progress")
                    .tag("status", tag(status))
                    .strongReference(true)
                    .register(registry);
        }
        Gauge.builder(ATTENTION, () -> transferRepository
                        .countByTransferStatusInAndAttentionRequiredTrue(TransferStatus.nonTerminal()))
                .description("Unresolved transfers that need a human")
                .strongReference(true)
                .register(registry);
        // Registered up front so that they read 0, not "missing", before the first attempt.
        for (RecoveryOutcome outcome : RecoveryOutcome.values()) {
            outcomeCounter(registry, outcome);
        }
    }

    static Counter outcomeCounter(MeterRegistry registry, RecoveryOutcome outcome) {
        return Counter.builder(OUTCOMES)
                .description("Results of recovery attempts")
                .tag("outcome", tag(outcome))
                .register(registry);
    }

    private static String tag(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
