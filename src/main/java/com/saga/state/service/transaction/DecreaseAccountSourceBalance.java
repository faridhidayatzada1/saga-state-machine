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
 * Forward step 1: debit the source account.
 * Accepted → {@code SOURCE_BALANCE_DECREASED}. Rejected → {@code FAILED} (no money moved, nothing to undo).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DecreaseAccountSourceBalance implements Transition<TransferDto> {

    private static final TransitionType TYPE = TransitionType.DECREASE_SOURCE_BALANCE;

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
                transfer.getAmount().negate()));

        return switch (outcome) {
            case ACCEPTED -> TransferStatus.SOURCE_BALANCE_DECREASED;
            case REJECTED -> TransferStatus.FAILED;
        };
    }
}
