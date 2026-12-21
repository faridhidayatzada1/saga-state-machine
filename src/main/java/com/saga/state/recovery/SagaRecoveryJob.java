package com.saga.state.recovery;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Periodically resumes sagas that stopped half way (crash, bank outage, lost request).
 * <p>
 * Only decides <i>when</i>: {@link SagaRecoveryClaimService} picks the transfers and
 * {@link SagaRecoveryProcessor} resumes them. {@code fixedDelay} guarantees that rounds of one instance
 * never overlap. Turn off with {@code saga.recovery.enabled=false}.
 */
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "saga.recovery", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SagaRecoveryJob {

    private static final String INTERVAL = "${saga.recovery.interval:" + SagaRecoveryProperties.DEFAULT_INTERVAL + "}";

    private final SagaRecoveryClaimService claimService;
    private final SagaRecoveryProcessor processor;
    private final MeterRegistry meterRegistry;

    private volatile boolean stopping;

    @Scheduled(fixedDelayString = INTERVAL, initialDelayString = INTERVAL)
    public void recoverStuckSagas() {
        if (stopping) {
            return;
        }
        List<Long> claimed = claimService.claim();
        if (claimed.isEmpty()) {
            return;
        }

        Map<RecoveryOutcome, Integer> outcomes = new EnumMap<>(RecoveryOutcome.class);
        for (Long id : claimed) {
            if (stopping) {
                // The rest stays leased and is picked up again once the lease expires.
                break;
            }
            RecoveryOutcome outcome = recover(id);
            SagaMetrics.outcomeCounter(meterRegistry, outcome).increment();
            outcomes.merge(outcome, 1, Integer::sum);
        }
        log.info("Saga recovery round: claimed={} outcomes={}", claimed.size(), outcomes);
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        stopping = true;
    }

    /** The processor records step failures itself; this guards against failing to even do that. */
    private RecoveryOutcome recover(Long id) {
        try {
            return processor.recover(id);
        } catch (RuntimeException e) {
            log.error("Recovery of transfer {} crashed; it will be retried when its lease expires", id, e);
            return RecoveryOutcome.FAILED;
        }
    }
}
