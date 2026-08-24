package com.saga.state.service;


public interface Transition<T> {

    String getName();

    AccountStatus getTargetStatus();

    void applyProcessing(TransactionDto transactionDto);
}
