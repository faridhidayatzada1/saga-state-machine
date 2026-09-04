package com.saga.state.rest.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TransferResponseDto {

    private String idempotencyId;
    private String status;
    private String description;
}
