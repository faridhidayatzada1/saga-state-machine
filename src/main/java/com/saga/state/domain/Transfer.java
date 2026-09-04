package com.saga.state.domain;

import com.saga.state.service.TransferStatus;
import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
public class Transfer {

    @Id
    @GeneratedValue(strategy =  GenerationType.IDENTITY)
    private Long id;
    private Double amount;
    private String sourceIban;
    private String targetIban;
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    private TransferStatus transferStatus;
}
