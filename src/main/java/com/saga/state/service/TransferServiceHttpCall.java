package com.saga.state.service;

import com.saga.state.errors.BankUnavailableException;
import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.rest.mock.BankTransactionDto;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client of the bank API. Translates the wire protocol into the two things the saga cares about:
 * a definitive {@link BankOutcome}, or a {@link BankUnavailableException} when the outcome is unknown.
 * <p>
 * Retryable failures are repeated right away according to {@link BankRetryProperties}. Every attempt
 * sends the same request with the same idempotency id, so the bank applies it at most once.
 * A definitive answer (including a rejection) is never repeated.
 */
@Slf4j
@Service
@EnableConfigurationProperties(BankRetryProperties.class)
public class TransferServiceHttpCall {

    static final String RETRIES_METRIC = "saga.bank.retries";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(3);

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final URI bankUri;
    private final RetryTemplate retryTemplate;
    private final int maxAttempts;
    private final Counter retries;

    public TransferServiceHttpCall(@Value("${bank.api.url:http://localhost:8080/v1/mock/bank}") URI bankUri,
                                   BankRetryProperties retry,
                                   MeterRegistry meterRegistry) {
        this.bankUri = bankUri;
        this.maxAttempts = retry.maxAttempts();
        this.retries = Counter.builder(RETRIES_METRIC)
                .description("Bank calls repeated after a passing failure")
                .register(meterRegistry);
        this.retryTemplate = new RetryTemplate(RetryPolicy.builder()
                .maxRetries(retry.maxAttempts() - 1L)
                .delay(retry.initialDelay())
                .multiplier(retry.multiplier())
                .maxDelay(retry.maxDelay())
                .jitter(retry.jitter())
                .predicate(failure -> failure instanceof BankUnavailableException bank && bank.isRetryable())
                .build());
    }

    public BankOutcome executeHttpCall(BankTransactionDto dto) {
        AtomicInteger attempt = new AtomicInteger();
        try {
            return retryTemplate.execute(() -> callOnce(dto, attempt.incrementAndGet()));
        } catch (RetryException e) {
            if (e.getLastException() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new BankUnavailableException("Bank call failed: " + e.getMessage(), e);
        }
    }

    private BankOutcome callOnce(BankTransactionDto dto, int attempt) {
        if (attempt > 1) {
            retries.increment();
        }
        try {
            HttpResponse<String> response = send(dto);
            log.info("Bank answered idempotencyId={} attempt={} http={} body={}",
                    dto.getIdempotencyId(), attempt, response.statusCode(), response.body());

            if (response.statusCode() / 100 != 2) {
                throw toFailure(response.statusCode());
            }
            return toOutcome(parse(response.body()));
        } catch (BankUnavailableException e) {
            log.warn("Bank call failed idempotencyId={} attempt={}/{} retryable={}: {}",
                    dto.getIdempotencyId(), attempt, maxAttempts, e.isRetryable(), e.getMessage());
            throw e;
        }
    }

    /** A status other than 2xx is never a business answer of this API, only a question of retrying. */
    private static BankUnavailableException toFailure(int status) {
        String message = "Bank API answered with HTTP " + status;
        boolean passing = status / 100 == 5 || status == 408 || status == 429;
        return passing ? new BankUnavailableException(message) : BankUnavailableException.notRetryable(message);
    }

    private HttpResponse<String> send(BankTransactionDto dto) {
        try {
            HttpRequest request = HttpRequest.newBuilder(bankUri)
                    .header("Content-Type", "application/json")
                    .timeout(REQUEST_TIMEOUT)
                    .PUT(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(dto)))
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new BankUnavailableException("Bank API is not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw BankUnavailableException.notRetryable("Interrupted while calling the bank API", e);
        }
    }

    private TransferResponseDto parse(String body) {
        try {
            return objectMapper.readValue(body, TransferResponseDto.class);
        } catch (JacksonException e) {
            throw new BankUnavailableException("Bank API answered with an unreadable body", e);
        }
    }

    private BankOutcome toOutcome(TransferResponseDto body) {
        if (body == null || body.getStatus() == null) {
            throw BankUnavailableException.notRetryable("Bank API answered without a status");
        }
        return switch (body.getStatus()) {
            case TransferResponseDto.SUCCESS -> BankOutcome.ACCEPTED;
            case TransferResponseDto.FAILED -> BankOutcome.REJECTED;
            default -> throw BankUnavailableException.notRetryable(
                    "Bank API answered with unknown status " + body.getStatus());
        };
    }
}
