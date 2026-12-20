package com.saga.state.event;

import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.TransitionType;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/** Published after a saga step has been persisted. {@code transfer} already carries the new status. */
@Getter
public class TransactionTransitionEvent extends ApplicationEvent {

    private final TransferDto transfer;
    private final TransferStatus previousStatus;
    private final TransitionType transition;

    public TransactionTransitionEvent(Object source, TransferDto transfer,
                                      TransferStatus previousStatus, TransitionType transition) {
        super(source);
        this.transfer = transfer;
        this.previousStatus = previousStatus;
        this.transition = transition;
    }
}
