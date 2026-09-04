package com.saga.state.rest.mock;

import com.saga.state.rest.dto.TransferResponseDto;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.*;

import static java.util.stream.StreamSupport.stream;

@Slf4j
@RestController
@RequestMapping("/v1/mock/bank")
public class MockBankApi {

    private  Map<String, Double> accounts = new HashMap<>();
    private Set<TransferResponseDto> transactions = new HashSet<>();

    @PostConstruct
    private void init(){
        accounts.put("1234", 100.0);
        accounts.put("1235", 200.0);
    }

    @PutMapping
    public TransferResponseDto transfer(@RequestBody BankTransactionDto dto) {
        log.info("Received transaction in mock bank api {}",dto);
        try{
            return performTransaction(dto);
        }catch (Exception e){
            log.error("Error processing transaction: {}", e.getMessage());
            return buildResponse(dto.getIdempotencyId(), "FAILED", e.getMessage());
        }
    }

    public TransferResponseDto performTransaction(BankTransactionDto dto){
        final Optional<TransferResponseDto> existingTransaction = findTransaction(dto.getIdempotencyId());

        if (existingTransaction.isPresent()) {
            log.info("Transaction with idempotencyId {} already processed. Skipping.", dto.getIdempotencyId());
            return existingTransaction.get();
        }

        checkIfAccountExists(dto.getIban());

        final Double accountBalance = accounts.get(dto.getIban());

        BigDecimal subtract = subtractAmountFromBalance(accountBalance, dto.getAmount());

        checkIfHasSufficientBalance(subtract,dto,accountBalance);

        accounts.put(dto.getIban(), subtract.doubleValue());

        log.info("Updated amount for account {}", accounts);

        TransferResponseDto transferResponseDto = buildResponse(dto.getIdempotencyId(), "SUCCESS", "Transaction processed successfully");
        transactions.add(transferResponseDto);
        return transferResponseDto;
    }

    private BigDecimal subtractAmountFromBalance(Double balance, Double amount){

                final BigDecimal bigDecimalBalance = BigDecimal.valueOf(balance);
                return bigDecimalBalance.subtract(BigDecimal.valueOf(amount));
    }
    private Optional<TransferResponseDto> findTransaction(String idempotencyId){
        return transactions
                .stream()
                .filter(transaction -> transaction.getIdempotencyId().equals(idempotencyId))
                .findFirst();

    }
    private void checkIfAccountExists(String iban) {
        if (!accounts.containsKey(iban)) {
            throw new RuntimeException("Invalid Account Number: " + iban);
        }
    }

    private void checkIfHasSufficientBalance (BigDecimal subtract, BankTransactionDto dto, Double accountBalance) {
        if (subtract.compareTo(BigDecimal.valueOf(0)) < 0) {
            log.info("Insufficient balance for account {}: current balance {}, transaction amount {}", dto.getIban(), accountBalance, dto.getAmount());
            throw new RuntimeException("Insufficient balance");
        }
    }

    private TransferResponseDto buildResponse(String idempotencyId, String status, String description){
        return TransferResponseDto.builder()
                .idempotencyId(idempotencyId)
                .status(status)
                .description(description)
                .build();
    }

}
