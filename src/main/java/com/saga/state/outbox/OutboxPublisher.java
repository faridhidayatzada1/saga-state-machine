package com.saga.state.outbox;

import java.util.concurrent.CompletableFuture;

/** Sends one outbox event to the outside world. */
public interface OutboxPublisher {

    /**
     * @return completes only when the broker has durably accepted the message, exceptionally if it may
     *         not have
     */
    CompletableFuture<?> publish(OutboxEvent event);
}
