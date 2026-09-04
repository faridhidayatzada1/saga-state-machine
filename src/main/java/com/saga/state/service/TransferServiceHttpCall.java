package com.saga.state.service;

import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.rest.mock.BankTransactionDto;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

@Slf4j
@Service
public class TransferServiceHttpCall {

    ObjectMapper objectMapper = new ObjectMapper();

    @SneakyThrows
    public HttpResponse<TransferResponseDto> executeHttpCall(BankTransactionDto dto){
        String requestJson = objectMapper.writeValueAsString(dto);
        log.info("requestJson: {}",requestJson);
        HttpRequest increaseBalanceRequest = HttpRequest.newBuilder()
                .headers("Content-Type", "application/json")
                .uri(new URI("http://localhost:8080/v1/mock/bank"))
                .version(HttpClient.newHttpClient().version())
                .PUT(HttpRequest.BodyPublishers.ofString(requestJson))
                .build();
        HttpClient httpClient = HttpClient.newBuilder().build();
        final HttpResponse<TransferResponseDto> response = httpClient.send(increaseBalanceRequest, HttpResponse.BodyHandlers.ofString());
        log.info("http response status: {}, body: {}",response.statusCode(), response.body());
        return response;

    }
}
