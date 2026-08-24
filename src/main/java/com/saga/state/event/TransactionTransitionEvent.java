package com.saga.state.event;

import com.saga.state.service.AccountStatus;
import com.saga.state.service.TransactionDto;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class TransactionTransitionEvent extends ApplicationEvent {

    private final Object source;
    private final TransactionDto transactionDto;
    private final AccountStatus accountStatus;
    private final String transition;

    public TransactionTransitionEvent(Object source, TransactionDto transactionDto, AccountStatus accountStatus, String transition) {
        super(source);
        this.source = source;
        this.transactionDto = transactionDto;
        this.accountStatus = accountStatus;
        this.transition = transition;
    }
}
