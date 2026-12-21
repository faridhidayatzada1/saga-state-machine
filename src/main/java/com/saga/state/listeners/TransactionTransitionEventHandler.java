package com.saga.state.listeners;

import com.saga.state.event.TransactionTransitionEvent;
import com.saga.state.outbox.OutboxWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Puts every status transition into the outbox.
 * <p>
 * Deliberately a plain, synchronous {@link EventListener}: it runs inside the transaction that saves
 * the new status, so both are committed or neither is. Do not make it {@code @Async} or an after-commit
 * listener.
 */
@Component
@RequiredArgsConstructor
public class TransactionTransitionEventHandler {

    private final OutboxWriter outboxWriter;

    @EventListener
    public void on(TransactionTransitionEvent event) {
        outboxWriter.append(event.getTransfer(), event.getPreviousStatus());
    }
}
