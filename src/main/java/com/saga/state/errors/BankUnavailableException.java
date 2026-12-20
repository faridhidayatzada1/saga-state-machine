package com.saga.state.errors;

/**
 * The outcome of a bank call is <b>unknown</b> (timeout, connection error, 5xx, unreadable answer).
 * <p>
 * It must never be treated as a rejection: the money may or may not have moved. The saga keeps its
 * persisted status and the step is retried with the same idempotency id.
 */
public class BankUnavailableException extends RuntimeException {

    public BankUnavailableException(String message) {
        super(message);
    }

    public BankUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
