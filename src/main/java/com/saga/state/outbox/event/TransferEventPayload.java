package com.saga.state.outbox.event;

/**
 * @param idempotencyKey the client's key, to correlate the event with its request
 * @param status         status the transfer has entered
 * @param previousStatus status it left, {@code null} for {@code TransferCreated}
 * @param amount         plain decimal as a string, so that no consumer reads money as floating point
 * @param sourceIban     masked
 * @param targetIban     masked
 */
public record TransferEventPayload(
        String idempotencyKey,
        String status,
        String previousStatus,
        String amount,
        String sourceIban,
        String targetIban) {
}
