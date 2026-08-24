package com.saga.state.service.transaction;

import com.saga.state.service.AccountStatus;
import com.saga.state.service.TransactionDto;
import com.saga.state.service.Transition;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class Submit implements Transition<TransactionDto> {

    public static final String NAME = "submit";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public AccountStatus getTargetStatus() {
        return AccountStatus.IN_REVIEW;
    }

    @Override
    public void applyProcessing(TransactionDto transactionDto) {
        log.info("Transaction is transitioning to in review state {}, {}",NAME, transactionDto.getId());
        if (StringUtils.isNotBlank(transactionDto.getIban()) && transactionDto.getIban().length() < 6) {
            throw new IllegalArgumentException("IBAN is too short");
        }
    }
}