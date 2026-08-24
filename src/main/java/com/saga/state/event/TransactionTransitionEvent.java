package com.saga.state.event;

import com.saga.state.service.AccountStatus;
import com.saga.state.service.transaction.AccountDto;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class AccountTransitionEvent extends ApplicationEvent {

    private final Object source;
    private final AccountDto accountDto;
    private final AccountStatus accountStatus;
    private final String transition;

    public AccountTransitionEvent(Object source, AccountDto accountDto, AccountStatus accountStatus, String transition) {
        super(source);
        this.source = source;
        this.accountDto = accountDto;
        this.accountStatus = accountStatus;
        this.transition = transition;
    }
}
