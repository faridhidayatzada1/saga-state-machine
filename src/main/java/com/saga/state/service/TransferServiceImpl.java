package com.saga.state.service;

import com.saga.state.rest.dto.TransferRequestDto;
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
public class TransferServiceImpl implements TransferService{

    ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void transfer(String idempotency, TransferRequestDto dto) {
        log.info("idempotencyId, dto {} {}",idempotency,dto);

        //decrease source account balance
        BankTransactionDto decreaseBalance = new BankTransactionDto();
        decreaseBalance.setIban(dto.getSourceIban());
        decreaseBalance.setAmount((-1)*dto.getAmount());
        decreaseBalance.setIdempotencyId(idempotency+"dec");
        executeHttpCall(decreaseBalance);

        //increase target balance

        BankTransactionDto increaseBalance = new BankTransactionDto();
        increaseBalance.setIban(dto.getDestinationIban());
        increaseBalance.setAmount(dto.getAmount());
        increaseBalance.setIdempotencyId(idempotency+"inc");
        executeHttpCall(increaseBalance);


    }

    @SneakyThrows
    private void executeHttpCall(BankTransactionDto dto){
        String requestJson = objectMapper.writeValueAsString(dto);
        log.info("requestJson: {}",requestJson);
        HttpRequest increaseBalanceRequest = HttpRequest.newBuilder()
                .headers("Content-Type", "application/json")
                .uri(new URI("http://localhost:8080/v1/mock/bank"))
                .version(HttpClient.newHttpClient().version())
                .PUT(HttpRequest.BodyPublishers.ofString(requestJson))
                .build();
        HttpClient httpClient = HttpClient.newBuilder().build();
        final var response = httpClient.send(increaseBalanceRequest, HttpResponse.BodyHandlers.ofString());
        log.info("http response status: {}, body: {}",response.statusCode(), response.body());

    }
}
