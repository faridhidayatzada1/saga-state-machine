package com.saga.state.service;

/** A <b>definitive</b> answer of the bank. Unknown outcomes are exceptions, never a {@code BankOutcome}. */
public enum BankOutcome {

    /** The bank applied the operation (or had already applied it under the same idempotency id). */
    ACCEPTED,

    /** The bank refused the operation (insufficient funds, unknown account, ...). Nothing moved. */
    REJECTED
}
