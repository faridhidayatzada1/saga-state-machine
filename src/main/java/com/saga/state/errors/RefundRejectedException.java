package com.saga.state.errors;

/**
 * The bank refused to return debited money. Retrying alone is unlikely to help: a human has to look.
 */
public class RefundRejectedException extends IllegalStateException {

    public RefundRejectedException(Long transferId) {
        super("Bank rejected the refund of transfer " + transferId + "; manual intervention required");
    }
}
