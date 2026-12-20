package com.saga.state.service;

/**
 * One step of the saga.
 * <p>
 * Contract:
 * <ul>
 *   <li>Returns the status the transfer should move to. It must be a legal successor of the
 *       current status (see {@link TransferStatus#canMoveTo}) and is never {@code null}.</li>
 *   <li>A <em>definitive</em> business answer (the bank accepted or rejected the operation) is a
 *       return value. An <em>unknown</em> outcome (timeout, 5xx) must be thrown, so the persisted
 *       status stays untouched and the step can be retried with the same idempotency id.</li>
 *   <li>The step does not touch the database; persistence is done by {@link TransitionService}.</li>
 * </ul>
 */
public interface Transition<T> {

    TransitionType getType();

    TransferStatus applyProcessing(T transfer);
}
