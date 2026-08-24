package com.saga.state.service;

import lombok.Data;

@Data
public class TransactionDto {

    private Long id;
    private String name;
    private String iban;
    private String type;
    private String tin;
    private AccountStatus status;
}
