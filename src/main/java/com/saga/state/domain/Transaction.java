package com.saga.state.domain;

import com.saga.state.service.TransferStatus;
import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
public class Transaction {

    @Id
    @GeneratedValue(strategy =  GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String iban;
    private String type;

    @Enumerated(EnumType.STRING)
    private TransferStatus transferStatus;
}
