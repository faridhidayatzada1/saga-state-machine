package com.saga.state.service;

import lombok.Data;

@Data
public class TransferDto {

    private Long id;
    private String sourceIban;
    private String targetIban;
    private Double amount;
    private String idempotencyKey;
    private TransferStatus status;
}
