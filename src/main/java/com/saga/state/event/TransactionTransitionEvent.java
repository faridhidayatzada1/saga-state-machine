package com.saga.state.event;

import com.saga.state.service.TransferStatus;
import com.saga.state.service.TransferDto;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class TransactionTransitionEvent extends ApplicationEvent {

    private final Object source;
    private final TransferDto transferDto;
    private final TransferStatus transferStatus;
    private final String transition;

    public TransactionTransitionEvent(Object source, TransferDto transferDto, TransferStatus transferStatus, String transition) {
        super(source);
        this.source = source;
        this.transferDto = transferDto;
        this.transferStatus = transferStatus;
        this.transition = transition;
    }
}
