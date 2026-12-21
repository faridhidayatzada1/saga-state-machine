package com.saga.state.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Drains the outbox. A round hands out only one event per transfer, so it keeps going while something
 * gets through; otherwise a transfer's third event would wait two intervals.
 * Turn off with {@code outbox.enabled=false}.
 */
@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisherJob {

    private static final String INTERVAL = "${outbox.interval:" + OutboxProperties.DEFAULT_INTERVAL + "}";

    private final OutboxRelay relay;

    private volatile boolean stopping;

    @Scheduled(fixedDelayString = INTERVAL, initialDelayString = INTERVAL)
    public void drain() {
        while (!stopping && relay.publishBatch() > 0) {
            // next batch
        }
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        stopping = true;
    }
}
