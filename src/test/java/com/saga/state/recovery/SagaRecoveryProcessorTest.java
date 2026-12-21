package com.saga.state.recovery;

import com.saga.state.config.ModelMapperConfig;
import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.BankUnavailableException;
import com.saga.state.errors.Errors;
import com.saga.state.errors.RefundRejectedException;
import com.saga.state.repository.TransferRepository;
import com.saga.state.service.TransferSagaRunner;
import com.saga.state.service.TransferStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SagaRecoveryProcessorTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final TransferRepository repository = mock(TransferRepository.class);
    private final TransferSagaRunner runner = mock(TransferSagaRunner.class);
    private final SagaRecoveryProperties properties = new SagaRecoveryProperties(true, Duration.ofSeconds(10), Duration.ofMinutes(1),
            Duration.ofMinutes(5), 10, Duration.ofSeconds(30), Duration.ofMinutes(15), 5);
    private final SagaRecoveryProcessor processor = new SagaRecoveryProcessor(repository, runner,
            new RetryPolicy(properties, () -> 0.0), new ModelMapperConfig().modelMapper(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.fixed(NOW, ZoneOffset.UTC));

    private final Transfer transfer = Transfer.create("k", "1234", "1235", BigDecimal.TEN);

    @BeforeEach
    void setUp() {
        transfer.setId(1L);
        transfer.setTransferStatus(TransferStatus.SOURCE_BALANCE_DECREASED);
        when(repository.findById(1L)).thenReturn(Optional.of(transfer));
        when(repository.recordFailure(anyLong(), any(), anyInt(), any(), anyString(), anyBoolean())).thenReturn(1);
    }

    @Test
    void successfulRunIsFinishedAndRecordsNothing() {
        assertEquals(RecoveryOutcome.FINISHED, processor.recover(1L));
        verifyNothingRecorded();
    }

    @Test
    void bankOutageIsRecordedWithBackoff() {
        when(runner.run(any())).thenThrow(new BankUnavailableException("down"));
        transfer.setAttempts(2);

        assertEquals(RecoveryOutcome.FAILED, processor.recover(1L));

        verify(repository).recordFailure(1L, TransferStatus.SOURCE_BALANCE_DECREASED, 3, NOW.plusSeconds(120),
                "BankUnavailableException: down", false);
    }

    @Test
    void attentionIsRaisedAtTheThresholdAndImmediatelyForARejectedRefund() {
        when(runner.run(any())).thenThrow(new BankUnavailableException("down"));
        transfer.setAttempts(4);
        processor.recover(1L);
        verify(repository).recordFailure(eq(1L), any(), eq(5), any(), anyString(), eq(true));

        transfer.setTransferStatus(TransferStatus.COMPENSATING);
        transfer.setAttempts(0);
        org.mockito.Mockito.doThrow(new RefundRejectedException(1L)).when(runner).run(any());
        processor.recover(1L);
        verify(repository).recordFailure(eq(1L), eq(TransferStatus.COMPENSATING), eq(1), any(), anyString(), eq(true));
    }

    @Test
    void unexpectedErrorsAreRecordedTooAndTheMessageIsTruncated() {
        when(runner.run(any())).thenThrow(new IllegalArgumentException("x".repeat(2_000)));

        assertEquals(RecoveryOutcome.FAILED, processor.recover(1L));

        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(repository).recordFailure(anyLong(), any(), anyInt(), any(), error.capture(), anyBoolean());
        assertEquals(Transfer.MAX_ERROR_LENGTH, error.getValue().length());
        assertTrue(error.getValue().startsWith("IllegalArgumentException: xxx"));
    }

    @Test
    void concurrentProgressIsNotAFailure() {
        for (RuntimeException race : List.of(
                new OptimisticLockingFailureException("version"),
                new ApplicationException(Errors.CONCURRENT_TRANSFER_UPDATE, Map.of()),
                new ApplicationException(Errors.ACCOUNT_CANT_MAKE_TRANSACTION, Map.of()))) {
            org.mockito.Mockito.doThrow(race).when(runner).run(any());
            assertEquals(RecoveryOutcome.SKIPPED, processor.recover(1L));
        }
        verifyNothingRecorded();
    }

    @Test
    void missingOrFinishedTransfersAreNotRun() {
        assertEquals(RecoveryOutcome.SKIPPED, processor.recover(99L));
        transfer.setTransferStatus(TransferStatus.COMPLETED);
        assertEquals(RecoveryOutcome.SKIPPED, processor.recover(1L));
        verify(runner, never()).run(any());
    }

    @Test
    void aNonRetryableBankAnswerRaisesAttentionAtOnce() {
        when(runner.run(any())).thenThrow(BankUnavailableException.notRetryable("HTTP 401"));

        processor.recover(1L);

        verify(repository).recordFailure(eq(1L), any(), eq(1), any(), anyString(), eq(true));
    }

    private void verifyNothingRecorded() {
        verify(repository, never()).recordFailure(anyLong(), any(), anyInt(), any(), anyString(), anyBoolean());
    }
}
