package com.saga.state.rest;

import com.saga.state.rest.dto.TransferRequestDto;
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
    public void transfer(@PathVariable String idempotencyId,
                         @RequestBody TransferRequestDto transferRequestDto) {
        log.info("Transfer request received: idempotencyId={}, transferRequestDto={}",
                idempotencyId, transferRequestDto);
        transferService.transfer(idempotencyId, transferRequestDto);

    }
}
