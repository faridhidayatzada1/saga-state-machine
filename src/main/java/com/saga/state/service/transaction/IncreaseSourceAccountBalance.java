package com.saga.state.service.transaction;

import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.BankOutcome;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;
import com.saga.state.service.TransitionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Compensation: return the debited money to the source account.
 * Accepted → {@code COMPENSATED}.
 * <p>
 * A refund must not be refused. If the bank does reject it the saga stays in {@code COMPENSATING}
 * (the debt is still recorded) and the failure surfaces loudly for manual intervention instead of
 * silently ending in a terminal state.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IncreaseSourceAccountBalance implements Transition<TransferDto> {

    private static final TransitionType TYPE = TransitionType.INCREASE_SOURCE_BALANCE;

    private final TransferServiceHttpCall bank;

    @Override
    public TransitionType getType() {
        return TYPE;
    }

    @Override
    public TransferStatus applyProcessing(TransferDto transfer) {
        log.info("{} transfer={}", TYPE, transfer.getId());
        BankOutcome outcome = bank.executeHttpCall(BankTransactionDto.of(
                TYPE.idempotencyId(transfer.getIdempotencyKey()),
                transfer.getSourceIban(),
                transfer.getAmount()));

        if (outcome == BankOutcome.REJECTED) {
            throw new IllegalStateException("Bank rejected the refund of transfer " + transfer.getId()
                    + "; manual intervention required");
        }
        return TransferStatus.COMPENSATED;
    }
}
