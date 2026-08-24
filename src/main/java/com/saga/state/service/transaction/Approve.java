package com.saga.state.service.transaction;

import com.saga.state.service.AccountStatus;
import com.saga.state.service.TransactionDto;
import com.saga.state.service.Transition;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class Approve implements Transition<TransactionDto> {

    public static final String NAME = "approve";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public AccountStatus getTargetStatus() {
        return AccountStatus.APPROVED;
    }

    @Override
    public void applyProcessing(TransactionDto transactionDto) {
        log.info("Transaction is transitioning to approved state {}, {}",NAME, transactionDto.getId());

        if (transactionDto.getType().equalsIgnoreCase("business") && StringUtils.isNotBlank(transactionDto.getIban())) {
            throw new IllegalArgumentException("IBAN is too short for business account");
        }
    }
}
