package com.saga.state.service.transaction;

import com.saga.state.service.AccountStatus;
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
