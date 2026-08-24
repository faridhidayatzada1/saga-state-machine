package com.saga.state.rest.mock;

import lombok.Data;

@Data
public class BankTransactionDto {

    private String idempotencyId;
    private String iban;
    private Double amount;
}
