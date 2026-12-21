package com.saga.state.repository;

import com.saga.state.domain.Transfer;
import com.saga.state.errors.BankUnavailableException;
import com.saga.state.recovery.RecoveryOutcome;
import com.saga.state.recovery.SagaRecoveryProcessor;
import com.saga.state.recovery.SagaRecoveryClaimService;
import com.saga.state.recovery.SagaRecoveryProperties;
import com.saga.state.service.BankOutcome;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Needs a real, <b>empty, throwaway</b> Postgres ({@code SKIP LOCKED} cannot be faked). Runs only when
 * {@code SAGA_IT_DB_URL} is set (with {@code SAGA_IT_DB_USER} / {@code SAGA_IT_DB_PASSWORD}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "SAGA_IT_DB_URL", matches = ".+")
class TransferRepositoryPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SAGA_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("SAGA_IT_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("SAGA_IT_DB_PASSWORD"));
        registry.add("saga.recovery.enabled", () -> "false");
        registry.add("outbox.enabled", () -> "false");
    }

    @Autowired
    private TransferRepository repository;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SagaRecoveryProcessor processor;
    @Autowired
    private MeterRegistry meters;
    @MockitoBean
    private TransferServiceHttpCall bank;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS); // Postgres precision
    private final Instant staleBefore = now.minus(Duration.ofMinutes(1));
    private boolean ownsTable;

    @BeforeEach
    void requireEmptyTable() {
        ownsTable = repository.count() == 0;
        assumeTrue(ownsTable, "refusing to run against a database that already has transfers");
    }

    @AfterEach
    void cleanUp() {
        if (ownsTable) {
            repository.deleteAll();
        }
    }

    @Test
    void returnsOnlyStaleUnfinishedTransfersThatAreDueOldestFirst() {
        stored("stale-created", TransferStatus.CREATED, 10, null);
        stored("stale-debited", TransferStatus.SOURCE_BALANCE_DECREASED, 30, null);
        stored("stale-compensating-due", TransferStatus.COMPENSATING, 20, now.minusSeconds(1));
        stored("backing-off", TransferStatus.CREATED, 40, now.plusSeconds(60));
        stored("fresh", TransferStatus.CREATED, 0, null);
        stored("completed", TransferStatus.COMPLETED, 50, null);
        stored("compensated", TransferStatus.COMPENSATED, 50, null);
        stored("failed", TransferStatus.FAILED, 50, null);

        assertEquals(List.of("stale-debited", "stale-compensating-due", "stale-created"), claim(10));
        assertEquals(List.of("stale-debited", "stale-compensating-due"), claim(2));
    }

    @Test
    void rowsLockedByAnotherWorkerAreSkippedNotWaitedFor() throws Exception {
        stored("oldest", TransferStatus.CREATED, 30, null);
        stored("middle", TransferStatus.CREATED, 20, null);
        stored("newest", TransferStatus.CREATED, 10, null);

        transaction.executeWithoutResult(status -> {
            assertEquals(List.of("oldest", "middle"), keys(2));
            // A second worker on its own thread, connection and transaction, while the locks are held.
            List<String> other = CompletableFuture.supplyAsync(() -> claim(10))
                    .orTimeout(5, TimeUnit.SECONDS)
                    .join();
            assertEquals(List.of("newest"), other);
        });
    }

    @Test
    void claimLeasesTransfersWithoutTouchingTheirProgressUntilTheLeaseExpires() {
        Long id = stored("stuck", TransferStatus.SOURCE_BALANCE_DECREASED, 10, null);
        Transfer before = repository.findById(id).orElseThrow();

        assertEquals(List.of(id), claimService(now).claim());

        Transfer leased = repository.findById(id).orElseThrow();
        assertEquals(now.plus(Duration.ofMinutes(5)), leased.getNextAttemptAt());
        assertEquals(before.getUpdatedAt(), leased.getUpdatedAt());
        assertEquals(before.getVersion(), leased.getVersion());
        assertEquals(List.of(), claimService(now.plusSeconds(1)).claim(), "leased");
        assertEquals(List.of(id), claimService(now.plus(Duration.ofMinutes(6))).claim(), "lease expired");
    }

    @Test
    void aStatusCommitDoesNotOverwriteALeaseSetMeanwhile() {
        Long id = stored("racing", TransferStatus.CREATED, 10, null);

        transaction.executeWithoutResult(status -> {
            Transfer loaded = repository.findById(id).orElseThrow();
            CompletableFuture.supplyAsync(() -> claimService(now).claim()).orTimeout(5, TimeUnit.SECONDS).join();
            loaded.setTransferStatus(TransferStatus.SOURCE_BALANCE_DECREASED);
        });

        Transfer result = repository.findById(id).orElseThrow();
        assertEquals(TransferStatus.SOURCE_BALANCE_DECREASED, result.getTransferStatus());
        assertEquals(now.plus(Duration.ofMinutes(5)), result.getNextAttemptAt());
    }

    @Test
    void stuckSagaSurvivesABankOutageAndIsThenFinishedWithoutRepeatingTheDebit() {
        Long id = stored("stuck", TransferStatus.SOURCE_BALANCE_DECREASED, 10, null);
        Instant stuckSince = repository.findById(id).orElseThrow().getUpdatedAt();

        when(bank.executeHttpCall(any())).thenThrow(new BankUnavailableException("down"));
        assertEquals(RecoveryOutcome.FAILED, processor.recover(id));

        Transfer failed = repository.findById(id).orElseThrow();
        assertEquals(TransferStatus.SOURCE_BALANCE_DECREASED, failed.getTransferStatus());
        assertEquals(1, failed.getAttempts());
        assertEquals("BankUnavailableException: down", failed.getLastError());
        assertEquals(stuckSince, failed.getUpdatedAt(), "a failure is not progress");
        assertEquals(List.of(), claimService(now).claim(), "backing off");

        org.mockito.Mockito.reset(bank);
        when(bank.executeHttpCall(any())).thenReturn(BankOutcome.ACCEPTED);
        assertEquals(RecoveryOutcome.FINISHED, processor.recover(id));

        Transfer done = repository.findById(id).orElseThrow();
        assertEquals(TransferStatus.COMPLETED, done.getTransferStatus());
        assertEquals(0, done.getAttempts());
        assertEquals(null, done.getLastError());
        assertEquals(null, done.getNextAttemptAt());
        verify(bank).executeHttpCall(any()); // the credit only
    }

    @Test
    void metricsCountStuckAndFlaggedTransfersThatAreStillOpen() {
        stored("stuck-a", TransferStatus.COMPENSATING, 10, null);
        stored("stuck-b", TransferStatus.COMPENSATING, 10, null);
        stored("fresh", TransferStatus.COMPENSATING, 0, null);
        stored("done", TransferStatus.COMPLETED, 10, null);
        jdbc.update("update transfer set attention_required = true where idempotency_key in (?, ?)", "stuck-a", "done");

        assertEquals(2.0, meters.get("saga.transfers.stuck").tag("status", "compensating").gauge().value());
        assertEquals(0.0, meters.get("saga.transfers.stuck").tag("status", "created").gauge().value());
        assertEquals(1.0, meters.get("saga.transfers.attention").gauge().value());
    }

    private SagaRecoveryClaimService claimService(Instant at) {
        SagaRecoveryProperties properties =
                new SagaRecoveryProperties(true, Duration.ofSeconds(10), 
                Duration.ofMinutes(1), Duration.ofMinutes(5), 10, Duration.ofSeconds(30), Duration.ofMinutes(15), 5);
        return new SagaRecoveryClaimService(repository, transaction, properties, Clock.fixed(at, ZoneOffset.UTC));
    }

    private List<String> claim(int limit) {
        return transaction.execute(status -> keys(limit));
    }

    private List<String> keys(int limit) {
        return repository.findClaimable(TransferStatus.nonTerminal(), staleBefore, now, Limit.of(limit))
                .stream()
                .map(Transfer::getIdempotencyKey)
                .toList();
    }

    private Long stored(String key, TransferStatus status, int minutesOld, Instant nextAttemptAt) {
        Transfer transfer = Transfer.create(key, "1234", "1235", BigDecimal.ONE);
        transfer.setTransferStatus(status);
        transfer.setNextAttemptAt(nextAttemptAt);
        repository.saveAndFlush(transfer);
        // @UpdateTimestamp owns updated_at, so age the row behind Hibernate's back.
        jdbc.update("update transfer set updated_at = ? where id = ?",
                Timestamp.from(now.minus(Duration.ofMinutes(minutesOld))), transfer.getId());
        return transfer.getId();
    }
}
