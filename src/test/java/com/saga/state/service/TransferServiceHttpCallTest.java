package com.saga.state.service;

import com.saga.state.errors.BankUnavailableException;
import com.saga.state.rest.mock.BankTransactionDto;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The real client against a local HTTP server that answers whatever the test tells it to. */
class TransferServiceHttpCallTest {

    private HttpServer server;
    private TransferServiceHttpCall client;
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private volatile int status = 200;
    private volatile String body = "";
    /** Statuses of the first requests; afterwards {@link #status} applies. */
    private final Queue<Integer> firstStatuses = new ConcurrentLinkedQueue<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/bank", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Integer scripted = firstStatuses.poll();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(scripted != null ? scripted : status, bytes.length == 0 ? -1 : bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = client(3);
    }

    private TransferServiceHttpCall client(int maxAttempts) {
        return new TransferServiceHttpCall(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/bank"),
                new BankRetryProperties(maxAttempts, Duration.ofMillis(1), 2, Duration.ofMillis(5), Duration.ZERO),
                meters);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void successAndFailedAreDefinitiveOutcomes() {
        body = "{\"status\":\"SUCCESS\"}";
        assertEquals(BankOutcome.ACCEPTED, call());
        body = "{\"status\":\"FAILED\"}";
        assertEquals(BankOutcome.REJECTED, call());
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503, 504, 408, 429})
    void passingHttpFailuresAreRetryable(int code) {
        status = code;
        assertTrue(failure().isRetryable());
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 401, 403, 404, 409, 422})
    void otherHttpStatusesAreNotRetryable(int code) {
        status = code;
        assertFalse(failure().isRetryable());
    }

    @Test
    void aGarbledAnswerIsRetryableButAnUnknownProtocolIsNot() {
        body = "<html>proxy error</html>";
        assertTrue(failure().isRetryable());
        body = "{\"status\":\"PENDING\"}";
        assertFalse(failure().isRetryable());
        body = "{}";
        assertFalse(failure().isRetryable());
    }

    @Test
    void anUnreachableBankIsRetryable() {
        server.stop(0);
        assertTrue(failure().isRetryable());
    }

    @Test
    void aPassingFailureIsRetriedWithTheSameRequestUntilItSucceeds() {
        firstStatuses.add(503);
        firstStatuses.add(503);
        body = "{\"status\":\"SUCCESS\"}";

        assertEquals(BankOutcome.ACCEPTED, call());

        assertEquals(3, requests.size());
        assertEquals(1, requests.stream().distinct().count(), "same body, hence same idempotency id");
        assertEquals(2.0, retries(), "the first call is not a retry");
    }

    @Test
    void givesUpAfterMaxAttemptsWithTheLastFailure() {
        status = 503;

        BankUnavailableException failure = failure();

        assertEquals("Bank API answered with HTTP 503", failure.getMessage());
        assertEquals(3, requests.size());
    }

    @Test
    void whatCannotImproveIsNotRetried() {
        status = 400;
        failure();
        assertEquals(1, requests.size());

        status = 200;
        body = "{\"status\":\"FAILED\"}";
        assertEquals(BankOutcome.REJECTED, call());
        assertEquals(2, requests.size(), "a rejection is an answer, not a failure");
        assertEquals(0.0, retries());
    }

    @Test
    void oneAttemptSwitchesRetryingOff() {
        client = client(1);
        status = 503;

        failure();

        assertEquals(1, requests.size());
    }

    private double retries() {
        return meters.get("saga.bank.retries").counter().count();
    }

    private BankOutcome call() {
        return client.executeHttpCall(BankTransactionDto.of("k:step", "1234", BigDecimal.ONE));
    }

    private BankUnavailableException failure() {
        return assertThrows(BankUnavailableException.class, this::call);
    }
}
