package com.saga.state.service.transaction;

import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.Transition;

public class IncreaseTargetAccountBalance implements Transition<TransferDto> {

    public static final String NAME = "approve";

    @Override
    public String getName() {
        return NAME;
    }


    @Override
    public TransferStatus applyProcessing(TransferDto transferDto) {
        return null;
    }
}
