package com.saga.state.service;

import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.rest.mock.BankTransactionDto;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class TransferServiceImpl implements TransferService{

    private final TransferServiceHttpCall executeHttpCall;

    @Override
    public void transfer(String idempotency, TransferRequestDto dto) {
        log.info("idempotencyId, dto {} {}",idempotency,dto);


        BankTransactionDto increaseBalance = new BankTransactionDto();
        increaseBalance.setIban(dto.getDestinationIban());
        increaseBalance.setAmount(dto.getAmount());
        increaseBalance.setIdempotencyId(idempotency+"inc");
        executeHttpCall.executeHttpCall(increaseBalance);


    }


}
