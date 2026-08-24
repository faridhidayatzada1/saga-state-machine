package com.saga.state.service;

import com.saga.state.service.transaction.Approve;
import com.saga.state.service.transaction.Notify;
import com.saga.state.service.transaction.Reject;
import com.saga.state.service.transaction.Submit;

import java.util.Arrays;
import java.util.List;

public enum TransferStatus {

    DRAFT(Submit.NAME),
    IN_REVIEW(Approve.NAME, Reject.NAME),
    APPROVED(Approve.NAME, Notify.NAME),
    NOTIFIED();

    private final List<String> transactions;

    TransferStatus(String...transitions) {
        this.transactions = Arrays.asList(transitions);
    }

    public List<String> getTransactions() {
        return transactions;
    }
}
