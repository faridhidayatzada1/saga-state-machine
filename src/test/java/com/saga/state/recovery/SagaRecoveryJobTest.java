package com.saga.state.recovery;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SagaRecoveryJobTest {

    private final SagaRecoveryClaimService claimService = mock(SagaRecoveryClaimService.class);
    private final SagaRecoveryProcessor processor = mock(SagaRecoveryProcessor.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final SagaRecoveryJob job = new SagaRecoveryJob(claimService, processor, registry);

    @Test
    void oneCrashingTransferDoesNotStopTheRest() {
        when(claimService.claim()).thenReturn(List.of(1L, 2L, 3L));
        when(processor.recover(1L)).thenReturn(RecoveryOutcome.FINISHED);
        when(processor.recover(2L)).thenThrow(new IllegalStateException("database gone"));
        when(processor.recover(3L)).thenReturn(RecoveryOutcome.SKIPPED);

        job.recoverStuckSagas();

        verify(processor).recover(3L);
        for (RecoveryOutcome outcome : RecoveryOutcome.values()) {
            assertEquals(1.0, SagaMetrics.outcomeCounter(registry, outcome).count(), outcome.name());
        }
    }

    @Test
    void shutdownStopsTakingOnNewWorkInTheMiddleOfABatch() {
        when(claimService.claim()).thenReturn(List.of(1L, 2L));
        when(processor.recover(1L)).thenAnswer(invocation -> {
            job.stop();
            return RecoveryOutcome.FINISHED;
        });

        job.recoverStuckSagas();

        verify(processor, never()).recover(2L);
    }

    @Test
    void nothingIsClaimedOnceStopped() {
        job.stop();

        job.recoverStuckSagas();

        verify(claimService, never()).claim();
        verify(processor, never()).recover(anyLong());
    }
}
