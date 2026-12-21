package com.saga.state.service;

import com.saga.state.rest.dto.TransferRequestDto;

import java.util.Optional;

public interface TransferService {

    /**
     * Creates the transfer for {@code idempotencyKey} (or resumes it if it already exists) and drives
     * the saga until it reaches a terminal status.
     * <p>
     * Safe to retry: the same key with the same request never moves money twice; the same key with a
     * different request is rejected.
     */
    TransferDto transfer(String idempotencyKey, TransferRequestDto request);

    /** The persisted state of a transfer, without advancing it. */
    Optional<TransferDto> find(String idempotencyKey);
}
