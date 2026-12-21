package com.saga.state.outbox.event;

import java.time.Instant;
import java.util.UUID;

/**
 * The published message. Its JSON form is a contract with other services.
 * <p>
 * Delivery is at-least-once, so consumers must ignore an {@code eventId} they have already processed.
 * Events of one {@code transferId} are delivered in the order they happened; there is no order
 * between different transfers.
 * <p>
 * Evolving it: adding a field is compatible and consumers must ignore fields they do not know.
 * Removing, renaming or changing the meaning of a field requires a new {@link #CURRENT_VERSION}.
 *
 * @param eventId    unique per event and unchanged when redelivered
 * @param type       see {@link TransferEventType#wireName()}
 * @param version    version of this schema
 * @param transferId the aggregate, also the partition key
 * @param occurredAt when the status changed, not when the message was sent
 */
public record TransferEvent(
        UUID eventId,
        String type,
        int version,
        Long transferId,
        Instant occurredAt,
        TransferEventPayload payload) {

    public static final int CURRENT_VERSION = 1;
}
