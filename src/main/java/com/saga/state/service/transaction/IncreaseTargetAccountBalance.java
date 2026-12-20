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
 * Forward step 2: credit the target account.
 * Accepted → {@code COMPLETED}. Rejected → {@code COMPENSATING} (the source was already debited and
 * must be refunded).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IncreaseTargetAccountBalance implements Transition<TransferDto> {

    private static final TransitionType TYPE = TransitionType.INCREASE_TARGET_BALANCE;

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
                transfer.getTargetIban(),
                transfer.getAmount()));

        return switch (outcome) {
            case ACCEPTED -> TransferStatus.COMPLETED;
            case REJECTED -> TransferStatus.COMPENSATING;
        };
    }
}
