package com.saga.state.rest.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class TransferRequestDto {

    private BigDecimal amount;
    private String sourceIban;
    private String destinationIban;
}
