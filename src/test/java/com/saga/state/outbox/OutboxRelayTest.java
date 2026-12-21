package com.saga.state.outbox;

import com.saga.state.outbox.event.TransferEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final OutboxClaimService claimService = mock(OutboxClaimService.class);
    private final OutboxPublisher publisher = mock(OutboxPublisher.class);
    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxProperties properties = new OutboxProperties(true, Duration.ofSeconds(1), 10,
            Duration.ofMinutes(1), "t", Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofSeconds(8));
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final OutboxRelay relay = new OutboxRelay(claimService, publisher, repository,
            new TransactionTemplate(mock(PlatformTransactionManager.class)), properties,
            Clock.fixed(NOW, ZoneOffset.UTC), meters);

    private final OutboxEvent first = event(1);
    private final OutboxEvent second = event(2);
    private final OutboxEvent third = event(3);

    @Test
    void onlyAcknowledgedEventsAreMarkedPublished() {
        when(claimService.claim()).thenReturn(List.of(first, second));
        when(publisher.publish(first)).thenReturn(CompletableFuture.completedFuture(null));
        CompletableFuture<Object> later = new CompletableFuture<>();
        org.mockito.Mockito.doReturn(later).when(publisher).publish(second); // never acknowledged

        assertEquals(1, relay.publishBatch());

        verify(repository).markPublished(List.of(1L), NOW);
        assertEquals(1.0, OutboxMetrics.publishCounter(meters, "published").count());
        assertEquals(1.0, OutboxMetrics.publishCounter(meters, "failed").count());
        verify(repository).recordFailure(org.mockito.ArgumentMatchers.eq(2L), org.mockito.ArgumentMatchers.eq(1),
                org.mockito.ArgumentMatchers.eq(NOW.plusSeconds(1)), anyString());
    }

    @Test
    void anImmediateFailureStopsTheBatchAndGivesTheRestBack() {
        when(claimService.claim()).thenReturn(List.of(first, second, third));
        when(publisher.publish(first)).thenThrow(new IllegalStateException("broker down"));

        assertEquals(0, relay.publishBatch());

        verify(publisher, times(1)).publish(any());
        verify(repository).recordFailure(1L, 1, NOW.plusSeconds(1), "IllegalStateException: broker down");
        verify(repository).release(List.of(2L, 3L));
        verify(repository, never()).markPublished(any(), any());
    }

    @Test
    void backoffGrowsAndIsCapped() {
        assertEquals(List.of(1L, 2L, 4L, 8L, 8L), List.of(1, 2, 3, 4, 50).stream()
                .map(n -> properties.backoff(n).toSeconds())
                .toList());
    }

    @Test
    void theJobDrainsUntilNothingGetsThroughAndStopsOnShutdown() {
        OutboxRelay mocked = mock(OutboxRelay.class);
        when(mocked.publishBatch()).thenReturn(3, 1, 0);
        OutboxPublisherJob job = new OutboxPublisherJob(mocked);

        job.drain();
        verify(mocked, times(3)).publishBatch();

        job.stop();
        job.drain();
        verify(mocked, times(3)).publishBatch();
    }

    private static OutboxEvent event(long id) {
        OutboxEvent event = OutboxEvent.pending(
                new TransferEvent(UUID.randomUUID(), "TransferCreated", 1, id, NOW, null), "{}");
        ReflectionTestUtils.setField(event, "id", id);
        return event;
    }
}
