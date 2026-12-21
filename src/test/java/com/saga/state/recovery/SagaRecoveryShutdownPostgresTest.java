package com.saga.state.recovery;

import com.saga.state.SagaStateMachineApplication;
import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.BankOutcome;
import com.saga.state.service.BankRetryProperties;
import com.saga.state.service.TransferServiceHttpCall;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The real scheduled job with the settings of {@code application.yaml}: closing the application while
 * a recovery step is waiting for the bank must still persist its result.
 * <p>
 * Starts and closes the application itself (a cached {@code @SpringBootTest} context must not be closed).
 * Needs an empty, throwaway Postgres, see {@code TransferRepositoryPostgresTest}.
 */
@EnabledIfEnvironmentVariable(named = "SAGA_IT_DB_URL", matches = ".+")
class SagaRecoveryShutdownPostgresTest {

    private static final CountDownLatch BANK_CALLED = new CountDownLatch(1);

    @TestConfiguration(proxyBeanMethods = false)
    static class SlowBankConfiguration {

        @Bean
        @Primary
        TransferServiceHttpCall slowBank() {
            return new TransferServiceHttpCall(URI.create("http://unused.invalid"), BankRetryProperties.disabled(), new SimpleMeterRegistry()) {
                @Override
                public BankOutcome executeHttpCall(BankTransactionDto dto) {
                    BANK_CALLED.countDown();
                    try {
                        Thread.sleep(2_000);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException("shutdown interrupted the bank call", e);
                    }
                    return BankOutcome.ACCEPTED;
                }
            };
        }
    }

    @Test
    void shutdownWaitsForTheStepInProgressAndSavesIt() throws Exception {
        ConfigurableApplicationContext context =
                new SpringApplicationBuilder(SagaStateMachineApplication.class, SlowBankConfiguration.class)
                        .web(WebApplicationType.NONE)
                        .run("--spring.datasource.url=" + System.getenv("SAGA_IT_DB_URL"),
                                "--spring.datasource.username=" + System.getenv("SAGA_IT_DB_USER"),
                                "--spring.datasource.password=" + System.getenv("SAGA_IT_DB_PASSWORD"),
                                "--saga.recovery.interval=200ms", "--outbox.enabled=false");
        try (context) {
            SagaRecoveryProperties properties = context.getBean(SagaRecoveryProperties.class);
            assertEquals(Duration.ofMinutes(5), properties.lease());
            assertEquals(Duration.ofMinutes(15), properties.maxBackoff());
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            assumeTrue(jdbc.queryForObject("select count(*) from transfer", Long.class) == 0,
                    "refusing to run against a database that already has transfers");

            jdbc.update("""
                    insert into transfer(idempotency_key, source_iban, target_iban, amount, transfer_status,
                                         version, created_at, updated_at)
                    values ('shutdown', '1234', '1235', 5, 'SOURCE_BALANCE_DECREASED', 0,
                            now() - interval '10 min', now() - interval '10 min')
                    """);
            assertTrue(BANK_CALLED.await(20, TimeUnit.SECONDS), "the job never picked the transfer up");

            context.close();

            assertEquals("COMPLETED",
                    query("select transfer_status from transfer where idempotency_key = 'shutdown'"));
        } finally {
            query("delete from transfer where idempotency_key = 'shutdown' returning id");
        }
    }

    /** A connection of its own: the application's pool is gone after close. */
    private static String query(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(System.getenv("SAGA_IT_DB_URL"),
                System.getenv("SAGA_IT_DB_USER"), System.getenv("SAGA_IT_DB_PASSWORD"));
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getString(1) : null;
        }
    }
}
