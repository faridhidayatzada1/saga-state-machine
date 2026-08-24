package com.saga.state.rest.dto;

import lombok.Data;

@Data
public class TransferRequestDto {

    private Double amount;
    private String sourceIban;
    private String destinationIban;
}
