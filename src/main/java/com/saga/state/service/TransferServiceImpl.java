package com.saga.state.service;

import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.Errors;
import com.saga.state.repository.TransferRepository;
import com.saga.state.rest.dto.TransferRequestDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * The saga orchestrator.
 * <p>
 * It owns <i>which</i> step runs next (taken from {@link TransferStatus}); {@link TransitionService}
 * owns <i>how</i> a step runs and is persisted. It is deliberately not transactional: every step
 * commits on its own, so a crash between steps leaves a durable, resumable state and a retry with the
 * same idempotency key simply continues from there.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferServiceImpl implements TransferService {

    private static final int MAX_KEY_LENGTH = 128;

    private final TransferRepository transferRepository;
    private final TransitionService transitionService;
    private final ModelMapper modelMapper;

    @Override
    public TransferDto transfer(String idempotencyKey, TransferRequestDto request) {
        validate(idempotencyKey, request);
        log.info("Transfer requested: key={} {}", idempotencyKey, request);

        TransferDto current = modelMapper.map(findOrCreate(idempotencyKey, request), TransferDto.class);
        while (!current.getTransferStatus().isTerminal()) {
            TransitionType next = current.getTransferStatus().getNextTransition().orElseThrow();
            current = transitionService.apply(current.getId(), next);
        }

        log.info("Transfer {} finished with status {}", current.getId(), current.getTransferStatus());
        return current;
    }

    private Transfer findOrCreate(String key, TransferRequestDto request) {
        return transferRepository.findByIdempotencyKey(key)
                .map(existing -> requireSameRequest(existing, request))
                .orElseGet(() -> create(key, request));
    }

    private Transfer create(String key, TransferRequestDto request) {
        try {
            return transferRepository.saveAndFlush(Transfer.create(
                    key, request.getSourceIban(), request.getDestinationIban(), request.getAmount()));
        } catch (DataIntegrityViolationException e) {
            // Lost a race with a concurrent request carrying the same key: the winner's row is the truth.
            return transferRepository.findByIdempotencyKey(key)
                    .map(existing -> requireSameRequest(existing, request))
                    .orElseThrow(() -> e);
        }
    }

    private Transfer requireSameRequest(Transfer existing, TransferRequestDto request) {
        boolean same = existing.getSourceIban().equals(request.getSourceIban())
                && existing.getTargetIban().equals(request.getDestinationIban())
                && existing.getAmount().compareTo(request.getAmount()) == 0;
        if (!same) {
            throw new ApplicationException(Errors.IDEMPOTENCY_KEY_CONFLICT,
                    Map.of("idempotencyKey", existing.getIdempotencyKey()));
        }
        return existing;
    }

    private static void validate(String key, TransferRequestDto request) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw invalid("idempotency key must be 1.." + MAX_KEY_LENGTH + " characters");
        }
        if (request == null) {
            throw invalid("request body is required");
        }
        if (request.getAmount() == null || request.getAmount().signum() <= 0) {
            throw invalid("amount must be greater than zero");
        }
        if (isBlank(request.getSourceIban()) || isBlank(request.getDestinationIban())) {
            throw invalid("sourceIban and destinationIban are required");
        }
        if (request.getSourceIban().equals(request.getDestinationIban())) {
            throw invalid("source and destination accounts must differ");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ApplicationException invalid(String reason) {
        return new ApplicationException(Errors.INVALID_TRANSFER_REQUEST, Map.of("reason", reason));
    }
}
