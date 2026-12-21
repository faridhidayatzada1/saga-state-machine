package com.saga.state.outbox;

import com.saga.state.outbox.event.TransferEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Needs an empty, throwaway Postgres, see {@code TransferRepositoryPostgresTest}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {"saga.recovery.enabled=false", "outbox.enabled=false"})
@EnabledIfEnvironmentVariable(named = "SAGA_IT_DB_URL", matches = ".+")
class OutboxClaimPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SAGA_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("SAGA_IT_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("SAGA_IT_DB_PASSWORD"));
    }

    @Autowired
    private OutboxEventRepository repository;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MeterRegistry meters;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    private boolean ownsTable;

    @BeforeEach
    void requireEmptyTransfers() {
        ownsTable = jdbc.queryForObject("select count(*) from transfer", Long.class) == 0;
        assumeTrue(ownsTable, "refusing to run against a database that already has transfers");
        repository.deleteAll();
    }

    @AfterEach
    void cleanUp() {
        if (ownsTable) {
            repository.deleteAll();
        }
    }

    @Test
    void onlyTheOldestUnpublishedEventOfEachTransferIsHandedOutOneAfterAnother() {
        stored(1, "a1");
        stored(2, "b1");
        stored(1, "a2");
        stored(2, "b2");
        stored(1, "a3");

        assertEquals(List.of("a1", "b1"), claim(now, 100));
        published("a1");
        // b1 is still leased, so b2 stays hidden
        assertEquals(List.of("a2"), claim(now, 100));
        published("a2");
        published("b1");
        assertEquals(List.of("b2", "a3"), claim(now, 100));
    }

    @Test
    void aBackingOffHeadHoldsBackItsOwnTransferOnly() {
        stored(1, "a1");
        stored(1, "a2");
        stored(2, "b1");
        jdbc.update("update outbox_event set next_attempt_at = ? where type = 'a1'",
                Timestamp.from(now.plusSeconds(600)));

        assertEquals(List.of("b1"), claim(now, 100));
    }

    @Test
    void claimedEventsComeBackOnlyWhenTheLeaseExpires() {
        stored(1, "a1");

        assertEquals(List.of("a1"), claim(now, 100));
        assertEquals(List.of(), claim(now.plusSeconds(59), 100));
        assertEquals(List.of("a1"), claim(now.plusSeconds(61), 100));
    }

    @Test
    void theBatchIsLimitedAndOldestFirst() {
        stored(1, "a1");
        stored(2, "b1");
        stored(3, "c1");

        assertEquals(List.of("a1", "b1"), claim(now, 2));
        assertEquals(List.of("c1"), claim(now, 2));
    }

    @Test
    void anotherWorkerSkipsALockedHeadAndDoesNotGetItsSuccessorInstead() {
        stored(1, "a1");
        stored(1, "a2");
        stored(2, "b1");

        transaction.executeWithoutResult(status -> {
            assertEquals(List.of("a1"), types(repository.findPublishable(now, org.springframework.data.domain.Limit.of(1))));
            List<String> other = CompletableFuture.supplyAsync(() -> claim(now, 100))
                    .orTimeout(5, TimeUnit.SECONDS)
                    .join();
            assertEquals(List.of("b1"), other);
        });
    }

    @Test
    void cleanupDeletesOldPublishedEventsOnlyHoweverManyBatchesItTakes() {
        for (int i = 1; i <= 5; i++) {
            stored(i, "old" + i);
        }
        stored(6, "recent");
        stored(7, "unpublished");
        jdbc.update("update outbox_event set published_at = ? where type like ?",
                Timestamp.from(now.minus(Duration.ofDays(8))), "old%");
        published("recent");
        jdbc.update("update outbox_event set occurred_at = ? where type = ?",
                Timestamp.from(now.minus(Duration.ofDays(30))), "unpublished");

        new OutboxCleanupJob(repository, transaction,
                new OutboxCleanupProperties(Duration.ofDays(7), Duration.ofHours(1), 2),
                Clock.fixed(now, ZoneOffset.UTC)).purge();

        assertEquals(List.of("recent", "unpublished"),
                types(repository.findAll(Sort.by("id"))));
    }

    @Test
    void metricsShowTheBacklogAndTheAgeOfItsOldestEvent() {
        assertEquals(0.0, gauge("saga.outbox.pending"));
        assertEquals(0.0, gauge("saga.outbox.oldest.age"));

        stored(1, "waiting");
        stored(2, "waiting-longer");
        stored(3, "done");
        published("done");
        jdbc.update("update outbox_event set occurred_at = ? where type = ?",
                Timestamp.from(Instant.now().minusSeconds(120)), "waiting-longer");

        assertEquals(2.0, gauge("saga.outbox.pending"));
        double age = gauge("saga.outbox.oldest.age");
        assertTrue(age >= 120 && age < 180, "age was " + age);
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }

    private List<String> claim(Instant at, int batchSize) {
        OutboxClaimService service = new OutboxClaimService(repository, transaction,
                new OutboxProperties(true, Duration.ofSeconds(1), batchSize, Duration.ofMinutes(1), "t",
                        Duration.ofSeconds(15), Duration.ofSeconds(1), Duration.ofMinutes(1)),
                Clock.fixed(at, ZoneOffset.UTC));
        return types(service.claim());
    }

    private static List<String> types(List<OutboxEvent> events) {
        return events.stream().map(OutboxEvent::getType).toList();
    }

    /** The type doubles as a readable name of the row. */
    private void stored(long transferId, String name) {
        repository.saveAndFlush(OutboxEvent.pending(
                new TransferEvent(UUID.randomUUID(), name, 1, transferId, now, null), "{}"));
    }

    private void published(String name) {
        jdbc.update("update outbox_event set published_at = ? where type = ?", Timestamp.from(now), name);
    }
}
