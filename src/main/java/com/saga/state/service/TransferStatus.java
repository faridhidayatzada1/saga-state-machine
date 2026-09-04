package com.saga.state.service;

import com.saga.state.service.transaction.*;

import java.util.Arrays;
import java.util.List;

public enum TransferStatus {

    IN_PROGRESS(DecreaseAccountSourceBalance.NAME),
    SOURCE_BALANCE_DECREASED(IncreaseTargetAccountBalance.NAME),
    TARGET_BALANCE_INCREASED(IncreaseSourceAccountBalance.NAME),
    SOURCE_BALANCE_INCREASED(IncreaseSourceAccountBalance.NAME,
            IncreaseSourceAccountBalance.NAME);
//    SUCCESS(),
//    FAILED();

    private final List<String> transactions;

    TransferStatus(String...transitions) {
        this.transactions = Arrays.asList(transitions);
    }

    public List<String> getTransactions() {
        return transactions;
    }
}
