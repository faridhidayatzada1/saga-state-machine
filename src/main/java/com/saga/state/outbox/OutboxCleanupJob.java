package com.saga.state.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/** Keeps the outbox table from growing forever. Safe to run on several instances at once. */
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
@EnableConfigurationProperties(OutboxCleanupProperties.class)
@ConditionalOnProperty(prefix = "outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxCleanupJob {

    private static final String INTERVAL =
            "${outbox.cleanup.interval:" + OutboxCleanupProperties.DEFAULT_INTERVAL + "}";

    private final OutboxEventRepository outboxEventRepository;
    private final TransactionTemplate transactionTemplate;
    private final OutboxCleanupProperties properties;
    private final Clock clock;

    private volatile boolean stopping;

    // The short initial delay lets instances that are restarted often still clean up.
    @Scheduled(fixedDelayString = INTERVAL, initialDelayString = "1m")
    public void purge() {
        Instant publishedBefore = clock.instant().minus(properties.retention());
        long total = 0;
        int deleted = properties.batchSize();
        while (!stopping && deleted == properties.batchSize()) {
            deleted = Objects.requireNonNull(transactionTemplate.execute(tx ->
                    outboxEventRepository.deletePublished(publishedBefore, properties.batchSize())));
            total += deleted;
        }
        if (total > 0) {
            log.info("Deleted {} outbox events published before {}", total, publishedBefore);
        }
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        stopping = true;
    }
}
