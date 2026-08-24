package com.saga.state.service;


public interface Transition<T> {

    String getName();

    TransferStatus applyProcessing(TransferDto transferDto);
}
