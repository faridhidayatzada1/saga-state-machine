package com.saga.state.service;

import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.Errors;
import com.saga.state.event.TransactionTransitionEvent;
import com.saga.state.repository.TransferRepository;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Executes a single saga step with explicit transaction boundaries:
 * <ol>
 *   <li><b>tx 1</b> – load the transfer, check the step is allowed, take a snapshot;</li>
 *   <li><b>no transaction</b> – run the step (it calls the bank; no DB connection is held meanwhile);</li>
 *   <li><b>tx 2</b> – re-load, verify nobody moved the transfer meanwhile, persist the new status and
 *       publish the transition event.</li>
 * </ol>
 * If the step throws, nothing is persisted and the transfer stays where it was, so it can be retried.
 */
@Slf4j
@Service
public class TransitionServiceImpl implements TransitionService {

    private final TransferRepository transferRepository;
    private final ModelMapper modelMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Map<TransitionType, Transition<TransferDto>> transitions;

    public TransitionServiceImpl(TransferRepository transferRepository,
                                 ModelMapper modelMapper,
                                 ApplicationEventPublisher eventPublisher,
                                 TransactionTemplate transactionTemplate,
                                 List<Transition<TransferDto>> transitions) {
        this.transferRepository = transferRepository;
        this.modelMapper = modelMapper;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.transitions = index(transitions);
    }

    /** Fails fast at startup if a step has no implementation or more than one. */
    private static Map<TransitionType, Transition<TransferDto>> index(List<Transition<TransferDto>> beans) {
        Map<TransitionType, Transition<TransferDto>> index = new EnumMap<>(TransitionType.class);
        for (Transition<TransferDto> bean : beans) {
            Transition<TransferDto> previous = index.put(bean.getType(), bean);
            if (previous != null) {
                throw new IllegalStateException("More than one Transition implements " + bean.getType()
                        + ": " + previous.getClass().getSimpleName() + ", " + bean.getClass().getSimpleName());
            }
        }
        Set<TransitionType> missing = EnumSet.allOf(TransitionType.class);
        missing.removeAll(index.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("No Transition implementation for " + missing);
        }
        return Collections.unmodifiableMap(index);
    }

    @Override
    public TransferDto apply(Long transferId, TransitionType type) {
        TransferDto before = Objects.requireNonNull(transactionTemplate.execute(status -> {
            Transfer transfer = getTransfer(transferId);
            assertAllowed(transfer, type);
            return toDto(transfer);
        }));

        TransferStatus target = transitions.get(type).applyProcessing(before);
        if (!before.getTransferStatus().canMoveTo(target)) {
            throw new IllegalStateException("Transition " + type + " tried to move transfer " + transferId
                    + " from " + before.getTransferStatus() + " to illegal status " + target);
        }

        return Objects.requireNonNull(transactionTemplate.execute(status -> commit(before, type, target)));
    }

    @Override
    public List<TransitionType> getAllowedTransitions(Long transferId) {
        return getTransfer(transferId).getTransferStatus().getAllowedTransitions();
    }

    private TransferDto commit(TransferDto before, TransitionType type, TransferStatus target) {
        Transfer transfer = getTransfer(before.getId());
        TransferStatus from = before.getTransferStatus();
        if (transfer.getTransferStatus() != from) {
            throw new ApplicationException(Errors.CONCURRENT_TRANSFER_UPDATE, Map.of("id", before.getId()));
        }

        transfer.setTransferStatus(target);
        TransferDto after = toDto(transferRepository.save(transfer));
        log.info("Transfer {} {} --{}--> {}", after.getId(), from, type, target);
        eventPublisher.publishEvent(new TransactionTransitionEvent(this, after, from, type));
        return after;
    }

    private void assertAllowed(Transfer transfer, TransitionType type) {
        if (!transfer.getTransferStatus().getAllowedTransitions().contains(type)) {
            throw new ApplicationException(Errors.ACCOUNT_CANT_MAKE_TRANSACTION,
                    Map.of("id", transfer.getId(), "transition", type, "status", transfer.getTransferStatus()));
        }
    }

    private Transfer getTransfer(Long id) {
        return transferRepository.findById(id)
                .orElseThrow(() -> new ApplicationException(Errors.ACCOUNT_NOT_FOUND, Map.of("id", id)));
    }

    private TransferDto toDto(Transfer transfer) {
        return modelMapper.map(transfer, TransferDto.class);
    }
}
