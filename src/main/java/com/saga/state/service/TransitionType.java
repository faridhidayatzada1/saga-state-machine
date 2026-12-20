package com.saga.state.service;

import java.util.Locale;

/**
 * The closed set of steps the transfer saga can execute.
 * <p>
 * Every constant has exactly one {@link Transition} implementation (verified at startup by
 * {@link TransitionServiceImpl}). Which step may run in which state is decided by
 * {@link TransferStatus}, not here.
 */
public enum TransitionType {

    /** Forward step 1: debit the source account. */
    DECREASE_SOURCE_BALANCE,

    /** Forward step 2: credit the target account. */
    INCREASE_TARGET_BALANCE,

    /** Compensation: give the money back to the source account. */
    INCREASE_SOURCE_BALANCE;

    /**
     * Idempotency id used for the downstream bank call of this step.
     * <p>
     * It is derived from the transfer's own key, so a retry of the same step always reuses the same
     * id (the bank deduplicates it), while different steps of one transfer never collide.
     */
    public String idempotencyId(String transferIdempotencyKey) {
        return transferIdempotencyKey + ":" + name().toLowerCase(Locale.ROOT);
    }
}
