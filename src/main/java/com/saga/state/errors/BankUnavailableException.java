package com.saga.state.errors;

/**
 * The bank gave no definitive answer, so the outcome of the call is <b>unknown</b>.
 * <p>
 * It must never be treated as a rejection: the money may or may not have moved. The saga keeps its
 * persisted status and the step is repeated later with the same idempotency id.
 * <p>
 * {@link #isRetryable()} only says whether repeating the call <i>right away</i> can help:
 * <ul>
 *   <li>retryable: a passing condition (connection error, timeout, 5xx, 408, 429, garbled answer);</li>
 *   <li>not retryable: the same request would get the same answer (other HTTP statuses, unknown
 *       protocol). A configuration or integration problem that somebody has to fix.</li>
 * </ul>
 */
public class BankUnavailableException extends RuntimeException {

    private final boolean retryable;

    /** A retryable failure. */
    public BankUnavailableException(String message) {
        this(message, null, true);
    }

    /** A retryable failure. */
    public BankUnavailableException(String message, Throwable cause) {
        this(message, cause, true);
    }

    private BankUnavailableException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    public static BankUnavailableException notRetryable(String message) {
        return new BankUnavailableException(message, null, false);
    }

    public static BankUnavailableException notRetryable(String message, Throwable cause) {
        return new BankUnavailableException(message, cause, false);
    }

    public boolean isRetryable() {
        return retryable;
    }
}
