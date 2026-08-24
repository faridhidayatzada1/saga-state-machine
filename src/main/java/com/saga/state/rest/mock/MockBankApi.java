package com.saga.state.rest.mock;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.*;

@Slf4j
@RestController
@RequestMapping("/v1/mock/bank")
public class MockBankApi {

    private  Map<String, Double> accounts = new HashMap<>();
    private Set<String> transactions = new HashSet<>();

    @PostConstruct
    private void init(){
        accounts.put("1234", 100.0);
        accounts.put("12345", 200.0);
    }

    @PutMapping
    public void transfer(@RequestBody BankTransactionDto dto) {
        log.info("Received transaction in mock bank api {}",dto);
        final boolean contains = transactions.contains(dto.getIdempotencyId());
        if (contains) {
            return;
        } else {
            transactions.add(dto.getIdempotencyId());
        }
        if (accounts.containsKey(dto.getIban())) {
            Double accountBalance = accounts.get(dto.getIban());
                final BigDecimal bigDecimalBalance = BigDecimal.valueOf(accountBalance);
                final BigDecimal bigDecimalAmount = BigDecimal.valueOf(dto.getAmount()); //BigDecimal.valueOf((-1)*dto.getAmount());
                final BigDecimal subtract = bigDecimalBalance.subtract(bigDecimalAmount);
            log.info("Current amount for account {}: {}", dto.getIban(), accountBalance);
            log.info("Transaction amount: {}", dto.getAmount());
            if (dto.getAmount() < 0.0){
                if (bigDecimalBalance.compareTo(BigDecimal.valueOf(dto.getAmount())) < 0) {
                    log.info("Insufficient balance for account {}: current balance {}, transaction amount {}", dto.getIban(), accountBalance, dto.getAmount());
                    throw new RuntimeException("Insufficient balance");
                }
            }
                accounts.put(dto.getIban(), subtract.doubleValue());
            }else {
                throw new RuntimeException("Invalid account number");
            }
        log.info("Updated amount for account {}", accounts);
    }


}
