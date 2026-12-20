package com.saga.state.listeners;

import com.saga.state.event.TransactionTransitionEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TransactionTransitionEventHandler implements ApplicationListener<TransactionTransitionEvent> {

    @Override
    public void onApplicationEvent(TransactionTransitionEvent event) {
        log.info("Transfer {} transition {}: {} -> {}",
                event.getTransfer().getId(),
                event.getTransition(),
                event.getPreviousStatus(),
                event.getTransfer().getTransferStatus());
    }
}
