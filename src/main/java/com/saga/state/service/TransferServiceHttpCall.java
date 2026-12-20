package com.saga.state.service;

import com.saga.state.errors.BankUnavailableException;
import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.rest.mock.BankTransactionDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Client of the bank API. Translates the wire protocol into the two things the saga cares about:
 * a definitive {@link BankOutcome}, or a {@link BankUnavailableException} when the outcome is unknown.
 */
@Slf4j
@Service
public class TransferServiceHttpCall {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final URI bankUri;

    public TransferServiceHttpCall(@Value("${bank.api.url:http://localhost:8080/v1/mock/bank}") URI bankUri) {
        this.bankUri = bankUri;
    }

    public BankOutcome executeHttpCall(BankTransactionDto dto) {
        HttpResponse<String> response = send(dto);
        log.info("Bank answered idempotencyId={} http={} body={}",
                dto.getIdempotencyId(), response.statusCode(), response.body());

        if (response.statusCode() / 100 != 2) {
            throw new BankUnavailableException("Bank API answered with HTTP " + response.statusCode());
        }
        return toOutcome(parse(response.body()));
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
            throw new BankUnavailableException("Interrupted while calling the bank API", e);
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
            throw new BankUnavailableException("Bank API answered without a status");
        }
        return switch (body.getStatus()) {
            case TransferResponseDto.SUCCESS -> BankOutcome.ACCEPTED;
            case TransferResponseDto.FAILED -> BankOutcome.REJECTED;
            default -> throw new BankUnavailableException("Bank API answered with unknown status " + body.getStatus());
        };
    }
}
