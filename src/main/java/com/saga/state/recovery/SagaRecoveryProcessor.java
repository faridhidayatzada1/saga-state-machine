package com.saga.state.recovery;

import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.BankUnavailableException;
import com.saga.state.errors.Errors;
import com.saga.state.errors.RefundRejectedException;
import com.saga.state.repository.TransferRepository;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferSagaRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/**
 * Resumes one claimed transfer and records how it went.
 * <p>
 * A failing step never propagates to the caller, so one broken transfer cannot stop the others.
 * Success needs no bookkeeping here: every status change resets it ({@link Transfer#advanceTo}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SagaRecoveryProcessor {

    private final TransferRepository transferRepository;
    private final TransferSagaRunner sagaRunner;
    private final RetryPolicy retryPolicy;
    private final ModelMapper modelMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public RecoveryOutcome recover(Long transferId) {
        Optional<TransferDto> found = transferRepository.findById(transferId)
                .map(transfer -> modelMapper.map(transfer, TransferDto.class));
        if (found.isEmpty() || found.get().getTransferStatus().isTerminal()) {
            return RecoveryOutcome.SKIPPED;
        }

        TransferDto transfer = found.get();
        log.info("Recovering transfer {} from status {}", transferId, transfer.getTransferStatus());
        try {
            sagaRunner.run(transfer);
            return RecoveryOutcome.FINISHED;
        } catch (OptimisticLockingFailureException e) {
            return movedByAnotherWorker(transferId);
        } catch (ApplicationException e) {
            if (e.getError() == Errors.CONCURRENT_TRANSFER_UPDATE
                    || e.getError() == Errors.ACCOUNT_CANT_MAKE_TRANSACTION) {
                return movedByAnotherWorker(transferId);
            }
            return recordFailure(transferId, e);
        } catch (RuntimeException e) {
            return recordFailure(transferId, e);
        }
    }

    private RecoveryOutcome movedByAnotherWorker(Long transferId) {
        log.info("Transfer {} is being advanced by someone else, leaving it alone", transferId);
        return RecoveryOutcome.SKIPPED;
    }

    private RecoveryOutcome recordFailure(Long transferId, RuntimeException failure) {
        return transactionTemplate.execute(tx -> {
            // Re-read: the run may have completed some steps before failing.
            Transfer transfer = transferRepository.findById(transferId).orElse(null);
            if (transfer == null || transfer.getTransferStatus().isTerminal()) {
                return RecoveryOutcome.SKIPPED;
            }

            int attempts = transfer.getAttempts() + 1;
            boolean attention = transfer.isAttentionRequired()
                    || needsHumanNow(failure)
                    || retryPolicy.needsAttention(attempts);
            Duration delay = retryPolicy.backoff(attempts);

            int updated = transferRepository.recordFailure(transferId, transfer.getTransferStatus(), attempts,
                    clock.instant().plus(delay), describe(failure), attention);
            if (updated == 0) {
                return movedByAnotherWorker(transferId);
            }

            String message = "Recovery of transfer {} failed: status={} moneyInFlight={} attempt={} "
                    + "attentionRequired={} retryIn={}";
            Object[] details = {transferId, transfer.getTransferStatus(),
                    transfer.getTransferStatus().hasMoneyInFlight(), attempts, attention, delay, failure};
            if (attention || transfer.getTransferStatus().hasMoneyInFlight()) {
                log.error(message, details);
            } else {
                log.warn(message, details);
            }
            return RecoveryOutcome.FAILED;
        });
    }

    /** Failures that will not go away by waiting: no point in counting attempts before raising the flag. */
    private static boolean needsHumanNow(RuntimeException failure) {
        return failure instanceof RefundRejectedException
                || failure instanceof BankUnavailableException bank && !bank.isRetryable();
    }

    private static String describe(RuntimeException failure) {
        String text = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        return text.length() <= Transfer.MAX_ERROR_LENGTH ? text : text.substring(0, Transfer.MAX_ERROR_LENGTH);
    }
}
