package com.saga.state.rest.mock;

import com.saga.state.rest.dto.TransferResponseDto;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stand-in for the real bank. {@code amount} is a signed delta (negative = debit, positive = credit).
 * Business refusals are answered with HTTP 200 and {@code status=FAILED}; only successes are remembered
 * for idempotent replay.
 */
@Slf4j
@RestController
@RequestMapping("/v1/mock/bank")
public class MockBankApi {

    private final Map<String, BigDecimal> accounts = new ConcurrentHashMap<>();
    private final Set<TransferResponseDto> transactions = new HashSet<>();

    @PostConstruct
    private void init(){
        accounts.put("1234", BigDecimal.valueOf(100));
        accounts.put("1235", BigDecimal.valueOf(200));
    }

    @PutMapping
    public TransferResponseDto transfer(@RequestBody BankTransactionDto dto) {
        log.info("Received transaction in mock bank api {}",dto);
        try{
            return performTransaction(dto);
        }catch (Exception e){
            log.error("Error processing transaction: {}", e.getMessage());
            return buildResponse(dto.getIdempotencyId(), TransferResponseDto.FAILED, e.getMessage());
        }
    }

    public synchronized TransferResponseDto performTransaction(BankTransactionDto dto){
        final Optional<TransferResponseDto> existingTransaction = findTransaction(dto.getIdempotencyId());

        if (existingTransaction.isPresent()) {
            log.info("Transaction with idempotencyId {} already processed. Skipping.", dto.getIdempotencyId());
            return existingTransaction.get();
        }

        checkIfAccountExists(dto.getIban());

        final BigDecimal accountBalance = accounts.get(dto.getIban());
        final BigDecimal newBalance = accountBalance.add(dto.getAmount());

        checkIfHasSufficientBalance(newBalance, dto, accountBalance);

        accounts.put(dto.getIban(), newBalance);

        log.info("Updated amount for account {}", accounts);

        TransferResponseDto transferResponseDto = buildResponse(dto.getIdempotencyId(), TransferResponseDto.SUCCESS, "Transaction processed successfully");
        transactions.add(transferResponseDto);
        return transferResponseDto;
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

    private void checkIfHasSufficientBalance (BigDecimal newBalance, BankTransactionDto dto, BigDecimal accountBalance) {
        if (newBalance.signum() < 0) {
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
