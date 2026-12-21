package com.saga.state.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * One publishing round: claim, send, then record what the broker said.
 * <p>
 * An event is marked published only after its acknowledgement. A crash in between leads to it being
 * sent again, never to it being lost. The events of one batch belong to different transfers, so they
 * are sent concurrently without affecting order.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRelay {

    private static final int ERROR_AFTER_ATTEMPTS = 10;
    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboxClaimService claimService;
    private final OutboxPublisher publisher;
    private final OutboxEventRepository outboxEventRepository;
    private final TransactionTemplate transactionTemplate;
    private final OutboxProperties properties;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    private record Sending(OutboxEvent event, CompletableFuture<?> result) {
    }

    /** @return the number of events published; 0 when there is nothing to do or nothing gets through */
    public int publishBatch() {
        List<OutboxEvent> claimed = claimService.claim();
        if (claimed.isEmpty()) {
            return 0;
        }

        List<Sending> sending = new ArrayList<>();
        for (OutboxEvent event : claimed) {
            CompletableFuture<?> result = send(event);
            sending.add(new Sending(event, result));
            // Failed on the spot: the broker is unreachable and every further send would block too.
            if (result.isCompletedExceptionally()) {
                break;
            }
        }

        List<Long> published = new ArrayList<>();
        long deadline = System.nanoTime() + properties.sendTimeout().toNanos();
        for (Sending each : sending) {
            Throwable failure = await(each.result(), deadline);
            if (failure == null) {
                published.add(each.event().getId());
            } else {
                recordFailure(each.event(), failure);
            }
        }

        List<Long> notSent = claimed.subList(sending.size(), claimed.size()).stream()
                .map(OutboxEvent::getId)
                .toList();
        transactionTemplate.executeWithoutResult(tx -> {
            if (!published.isEmpty()) {
                outboxEventRepository.markPublished(published, clock.instant());
            }
            if (!notSent.isEmpty()) {
                outboxEventRepository.release(notSent);
            }
        });
        OutboxMetrics.publishCounter(meterRegistry, "published").increment(published.size());
        return published.size();
    }

    private CompletableFuture<?> send(OutboxEvent event) {
        try {
            return publisher.publish(event);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** @return {@code null} on success, otherwise why the event may not have arrived */
    private static Throwable await(CompletableFuture<?> result, long deadline) {
        try {
            result.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            return null;
        } catch (ExecutionException e) {
            return e.getCause();
        } catch (TimeoutException e) {
            return e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return e;
        }
    }

    private void recordFailure(OutboxEvent event, Throwable failure) {
        OutboxMetrics.publishCounter(meterRegistry, "failed").increment();
        int attempts = event.getAttempts() + 1;
        String error = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        String cut = error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
        transactionTemplate.executeWithoutResult(tx -> outboxEventRepository.recordFailure(
                event.getId(), attempts, clock.instant().plus(properties.backoff(attempts)), cut));

        String message = "Publishing outbox event failed: id={} type={} transferId={} attempt={}: {}";
        Object[] details = {event.getId(), event.getType(), event.getAggregateId(), attempts, cut};
        if (attempts >= ERROR_AFTER_ATTEMPTS) {
            log.error(message, details);
        } else {
            log.warn(message, details);
        }
    }
}
