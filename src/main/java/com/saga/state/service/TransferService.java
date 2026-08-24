package com.saga.state.service;

import com.saga.state.rest.dto.TransferRequestDto;

public interface TransferService {

    void transfer(String idempotency, TransferRequestDto dto);
}
