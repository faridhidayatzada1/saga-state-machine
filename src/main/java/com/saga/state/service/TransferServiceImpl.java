package com.saga.state.service;

import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.Errors;
import com.saga.state.outbox.OutboxWriter;
import com.saga.state.repository.TransferRepository;
import com.saga.state.rest.dto.TransferRequestDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Entry point of the transfer saga: validates the request, creates the transfer (or finds the existing
 * one for the same idempotency key) and hands it to {@link TransferSagaRunner}.
 * <p>
 * Deliberately not transactional: a retry with the same idempotency key simply resumes the saga from
 * its persisted status.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferServiceImpl implements TransferService {

    private static final int MAX_KEY_LENGTH = 128;

    private final TransferRepository transferRepository;
    private final TransferSagaRunner sagaRunner;
    private final ModelMapper modelMapper;
    private final TransactionTemplate transactionTemplate;
    private final OutboxWriter outboxWriter;

    @Override
    public TransferDto transfer(String idempotencyKey, TransferRequestDto request) {
        validate(idempotencyKey, request);
        log.info("Transfer requested: key={} {}", idempotencyKey, request);

        TransferDto transfer = modelMapper.map(findOrCreate(idempotencyKey, request), TransferDto.class);
        return sagaRunner.run(transfer);
    }

    @Override
    public Optional<TransferDto> find(String idempotencyKey) {
        return transferRepository.findByIdempotencyKey(idempotencyKey)
                .map(transfer -> modelMapper.map(transfer, TransferDto.class));
    }

    private Transfer findOrCreate(String key, TransferRequestDto request) {
        return transferRepository.findByIdempotencyKey(key)
                .map(existing -> requireSameRequest(existing, request))
                .orElseGet(() -> create(key, request));
    }

    /** The transfer and its "created" event are stored together. */
    private Transfer create(String key, TransferRequestDto request) {
        try {
            return Objects.requireNonNull(transactionTemplate.execute(tx -> {
                Transfer saved = transferRepository.saveAndFlush(Transfer.create(
                        key, request.getSourceIban(), request.getDestinationIban(), request.getAmount()));
                outboxWriter.append(modelMapper.map(saved, TransferDto.class), null);
                return saved;
            }));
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
