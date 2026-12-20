package com.saga.state.service;

import lombok.Data;

import java.math.BigDecimal;

/** Immutable-by-convention snapshot of a transfer handed to {@link Transition}s. */
@Data
public class TransferDto {

    private Long id;
    private String idempotencyKey;
    private String sourceIban;
    private String targetIban;
    private BigDecimal amount;
    private TransferStatus transferStatus;
}
