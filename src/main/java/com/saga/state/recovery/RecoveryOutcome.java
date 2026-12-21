package com.saga.state.recovery;

/** What one recovery attempt of a claimed transfer led to. */
public enum RecoveryOutcome {

    /** The saga reached a terminal status. */
    FINISHED,

    /** A step failed; the attempt was recorded and the transfer will be retried after a backoff. */
    FAILED,

    /** Nothing for this worker to do: the transfer is gone, already done, or someone else advanced it. */
    SKIPPED
}
