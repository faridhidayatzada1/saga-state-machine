package com.saga.state.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Drives a transfer forward until it reaches a terminal status.
 * <p>
 * This is the single place that knows how a saga is advanced. It is shared by every entry point
 * (the HTTP request path today, the recovery job next), so a resumed saga behaves exactly like a
 * fresh one. It is deliberately not transactional: every step commits on its own through
 * {@link TransitionService}, so a crash between steps leaves a durable, resumable state.
 * <p>
 * Safe to call on a transfer in any status: a terminal one is returned untouched, and a step that
 * was already applied is never repeated because the next step always comes from the persisted status.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TransferSagaRunner {

    private final TransitionService transitionService;

    /**
     * @param transfer the transfer in its last known state
     * @return the transfer in its terminal status
     * @throws RuntimeException if a step fails; the transfer then stays in its last persisted status
     *         and can be run again
     */
    public TransferDto run(TransferDto transfer) {
        TransferDto current = transfer;
        while (!current.getTransferStatus().isTerminal()) {
            TransitionType next = current.getTransferStatus().getNextTransition().orElseThrow();
            current = transitionService.apply(current.getId(), next);
        }
        log.info("Transfer {} finished with status {}", current.getId(), current.getTransferStatus());
        return current;
    }
}
