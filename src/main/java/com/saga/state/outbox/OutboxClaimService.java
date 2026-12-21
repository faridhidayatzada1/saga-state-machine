package com.saga.state.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Claims events for this instance in one short transaction: select with {@code SKIP LOCKED}, then
 * lease. No database lock or connection is held while talking to the broker.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxClaimService {

    private final OutboxEventRepository outboxEventRepository;
    private final TransactionTemplate transactionTemplate;
    private final OutboxProperties properties;
    private final Clock clock;

    /**
     * @return detached snapshots of the claimed events, at most one per transfer, oldest first;
     *         empty if nothing is due
     */
    public List<OutboxEvent> claim() {
        return Objects.requireNonNull(transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            List<OutboxEvent> events =
                    outboxEventRepository.findPublishable(now, Limit.of(properties.batchSize()));
            if (!events.isEmpty()) {
                outboxEventRepository.leaseUntil(events.stream().map(OutboxEvent::getId).toList(),
                        now.plus(properties.lease()));
            }
            return events;
        }));
    }
}
