package com.saga.state.service;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class TransferSagaRunnerTest {

    private final TransitionService transitionService = mock(TransitionService.class);
    private final TransferSagaRunner runner = new TransferSagaRunner(transitionService);

    @Test
    void terminalTransferIsReturnedUntouched() {
        TransferDto done = transfer(TransferStatus.COMPLETED);

        assertSame(done, runner.run(done));

        verify(transitionService, never()).apply(anyLong(), any());
    }

    @Test
    void runsOnlyTheRemainingStepsWhenResumedMidSaga() {
        when(transitionService.apply(7L, TransitionType.INCREASE_TARGET_BALANCE))
                .thenReturn(transfer(TransferStatus.COMPLETED));

        TransferDto result = runner.run(transfer(TransferStatus.SOURCE_BALANCE_DECREASED));

        assertEquals(TransferStatus.COMPLETED, result.getTransferStatus());
        verify(transitionService).apply(7L, TransitionType.INCREASE_TARGET_BALANCE);
        verifyNoMoreInteractions(transitionService);
    }

    @Test
    void followsTheCompensationPathStepByStep() {
        when(transitionService.apply(7L, TransitionType.DECREASE_SOURCE_BALANCE))
                .thenReturn(transfer(TransferStatus.SOURCE_BALANCE_DECREASED));
        when(transitionService.apply(7L, TransitionType.INCREASE_TARGET_BALANCE))
                .thenReturn(transfer(TransferStatus.COMPENSATING));
        when(transitionService.apply(7L, TransitionType.INCREASE_SOURCE_BALANCE))
                .thenReturn(transfer(TransferStatus.COMPENSATED));

        TransferDto result = runner.run(transfer(TransferStatus.CREATED));

        assertEquals(TransferStatus.COMPENSATED, result.getTransferStatus());
        InOrder order = inOrder(transitionService);
        order.verify(transitionService).apply(7L, TransitionType.DECREASE_SOURCE_BALANCE);
        order.verify(transitionService).apply(7L, TransitionType.INCREASE_TARGET_BALANCE);
        order.verify(transitionService).apply(7L, TransitionType.INCREASE_SOURCE_BALANCE);
    }

    @Test
    void aFailingStepPropagatesSoTheCallerCanRetryLater() {
        when(transitionService.apply(7L, TransitionType.DECREASE_SOURCE_BALANCE))
                .thenThrow(new IllegalStateException("boom"));

        assertThrows(IllegalStateException.class, () -> runner.run(transfer(TransferStatus.CREATED)));
    }

    private static TransferDto transfer(TransferStatus status) {
        TransferDto dto = new TransferDto();
        dto.setId(7L);
        dto.setIdempotencyKey("k");
        dto.setSourceIban("1234");
        dto.setTargetIban("1235");
        dto.setAmount(BigDecimal.TEN);
        dto.setTransferStatus(status);
        return dto;
    }
}
