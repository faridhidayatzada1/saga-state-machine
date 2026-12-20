package com.saga.state.rest;

import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/v1/transfer")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    @PutMapping("/{idempotencyId}")
    public TransferResponseDto transfer(@PathVariable String idempotencyId,
                                        @RequestBody TransferRequestDto transferRequestDto) {
        log.info("Transfer request received: idempotencyId={}, transferRequestDto={}",
                idempotencyId, transferRequestDto);
        TransferDto result = transferService.transfer(idempotencyId, transferRequestDto);
        return TransferResponseDto.builder()
                .idempotencyId(result.getIdempotencyKey())
                .status(result.getTransferStatus().name())
                .build();
    }
}
