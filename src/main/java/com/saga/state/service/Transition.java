package com.saga.state.service;


import org.springframework.stereotype.Component;

@Component
public interface Transition<T> {

    String getName();

    TransferStatus getTargetStatus();

    String applyProcessing(TransferDto transferDto);
}
