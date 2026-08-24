package com.saga.state.service.transaction;

import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class DecreaseAccountSourceBalance implements Transition<TransferDto> {

    private static final String NAME = "approve";

    @Override
    public String getName() {
        return NAME;
    }


    @Override
    public TransferStatus applyProcessing(TransferDto transferDto) {
        log.info("DecreaseAccountSourceBalance.applyProcessing: transferDto={}", transferDto);
        if (transferDto.getType().equalsIgnoreCase("corporate")
        && StringUtils.isBlank(transferDto.getIban())) {
            log.error("DecreaseAccountSourceBalance.applyProcessing: source account is blank for corporate transfer");
            throw new RuntimeException("Source account is blank for corporate transfer");
        }
        return null;
    }
}
