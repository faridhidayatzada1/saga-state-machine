package com.saga.state.rest.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response envelope shared by the transfer API and the (mock) bank API.
 * The no-args constructor is required so the bank's JSON answer can be deserialized.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferResponseDto {

    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";

    private String idempotencyId;
    private String status;
    private String description;
}
