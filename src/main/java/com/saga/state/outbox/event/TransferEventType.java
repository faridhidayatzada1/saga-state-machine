package com.saga.state.outbox.event;

import com.saga.state.service.TransferStatus;

/**
 * The facts a transfer publishes: one for every status it can enter.
 * <p>
 * {@link #wireName()} is part of the public contract. Renaming a Java constant is fine, changing a
 * wire name breaks consumers.
 */
public enum TransferEventType {

    TRANSFER_CREATED("TransferCreated"),
    SOURCE_DEBITED("SourceDebited"),
    TRANSFER_COMPLETED("TransferCompleted"),
    /** The target credit was rejected; a refund is owed. */
    TRANSFER_COMPENSATING("TransferCompensating"),
    /** The debited money has been returned. */
    TRANSFER_COMPENSATED("TransferCompensated"),
    /** Rejected before any money moved. */
    TRANSFER_FAILED("TransferFailed");

    private final String wireName;

    TransferEventType(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /** The event announcing that a transfer has entered {@code status}. */
    public static TransferEventType forStatus(TransferStatus status) {
        // No default branch on purpose: a new status must not compile without its event.
        return switch (status) {
            case CREATED -> TRANSFER_CREATED;
            case SOURCE_BALANCE_DECREASED -> SOURCE_DEBITED;
            case COMPLETED -> TRANSFER_COMPLETED;
            case COMPENSATING -> TRANSFER_COMPENSATING;
            case COMPENSATED -> TRANSFER_COMPENSATED;
            case FAILED -> TRANSFER_FAILED;
        };
    }
}
