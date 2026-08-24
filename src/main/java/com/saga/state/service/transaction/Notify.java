package com.saga.state.service.transaction;

import com.saga.state.service.AccountStatus;
import com.saga.state.service.TransactionDto;
import com.saga.state.service.Transition;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class Notify implements Transition<TransactionDto> {

    public static final String NAME = "notify";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public AccountStatus getTargetStatus() {
        return AccountStatus.NOTIFIED;
    }

    @Override
    public void applyProcessing(TransactionDto transactionDto) {
        log.info("Transaction is transitioning to notification {}, {}",NAME, transactionDto.getId());
    }
}
