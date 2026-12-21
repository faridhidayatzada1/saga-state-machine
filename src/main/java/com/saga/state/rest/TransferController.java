package com.saga.state.rest;

import com.saga.state.errors.BankUnavailableException;
import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.rest.dto.TransferResponseDto;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

@Slf4j
@RestController
@RequestMapping("/v1/transfer")
@RequiredArgsConstructor
public class TransferController {

    private static final String IN_PROGRESS = "Transfer accepted and still in progress; "
            + "query it with GET to learn the result";

    private final TransferService transferService;

    /**
     * {@code 200}: the transfer reached a terminal status.
     * {@code 202}: the bank did not answer. The transfer is stored and saga recovery will finish it;
     * {@code Location} says where to ask for the result.
     */
    @PutMapping("/{idempotencyId}")
    public ResponseEntity<TransferResponseDto> transfer(@PathVariable String idempotencyId,
                                                        @RequestBody TransferRequestDto transferRequestDto) {
        log.info("Transfer request received: idempotencyId={}, transferRequestDto={}",
                idempotencyId, transferRequestDto);
        try {
            TransferDto result = transferService.transfer(idempotencyId, transferRequestDto);
            return ResponseEntity.ok(toResponse(result, null));
        } catch (BankUnavailableException e) {
            log.warn("Transfer {} left for recovery: {}", idempotencyId, e.getMessage());
            // The bank is only called after the transfer has been stored, so it is there.
            TransferDto current = transferService.find(idempotencyId).orElseThrow(() -> e);
            URI location = UriComponentsBuilder.fromPath("/v1/transfer/{id}").build(idempotencyId);
            return ResponseEntity.accepted().location(location).body(toResponse(current, IN_PROGRESS));
        }
    }

    /** Current status of a transfer; never moves it forward. */
    @GetMapping("/{idempotencyId}")
    public ResponseEntity<TransferResponseDto> status(@PathVariable String idempotencyId) {
        return ResponseEntity.of(transferService.find(idempotencyId).map(transfer -> toResponse(transfer, null)));
    }

    private static TransferResponseDto toResponse(TransferDto transfer, String description) {
        return TransferResponseDto.builder()
                .idempotencyId(transfer.getIdempotencyKey())
                .status(transfer.getTransferStatus().name())
                .description(description)
                .build();
    }
}
