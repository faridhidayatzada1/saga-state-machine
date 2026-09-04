package com.saga.state.service;

import com.saga.state.config.ModelMapperConfig;
import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.Errors;
import com.saga.state.event.TransactionTransitionEvent;
import com.saga.state.repository.TransferRepository;
import jakarta.annotation.PostConstruct;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransitionServiceImpl implements TransactionService<String> {

    private final TransferRepository transferRepository;
    private final ModelMapperConfig modelMapper;
    private final List<Transition<TransferDto>> transitions; // ← Spring inject edir
    private final ApplicationEventPublisher eventPublisher;

    // transactionMap artıq field deyil
    private Map<String, Transition<TransferDto>> transactionMap;
    @PostConstruct
    public void init() {
        this.transactionMap = transitions.stream()
                .collect(Collectors.toMap(Transition::getName, t -> t));
    }

    @Override
    @Transactional
    public Optional<String> transaction(Long id, String transStr) {
       if (transStr == null){
           log.error("Transition is null for transaction id {}. Calling transition ", id);
           return Optional.empty();
       }
        System.out.println("transStr "+transStr);
       validateTransaction(transStr);
       Transition transferTransition = transactionMap.get(transStr.toLowerCase());
       Transfer transfer = retrieveTransfer(id);
       final Transition<TransferDto> transition = getTransaction(id, transStr);
       String nextTransition = transition.applyProcessing(modelMapper.modelMapper().map(transfer, TransferDto.class));
        System.out.println("nextTransition: "+nextTransition);
       updateStatus(transfer, transition, transferTransition.getTargetStatus());
       return Optional.ofNullable(nextTransition);
    }



    public boolean validateTransaction(String transaction){
        System.out.println("transactionMap "+transactionMap);
        final boolean contains =  transactionMap.containsKey(transaction);
        if (!contains){
            throw new ApplicationException(Errors.INVALID_ACCOUNT_STATUS, Map.of("transaction", transaction));
        }
        return false;
    }

    @Override
    public List<String> getAllowedTransitions(Long id) {
        return retrieveTransfer(id).getTransferStatus().getTransactions();
    }

    private Transition<TransferDto> getTransaction(Long accountId, String transaction){
        final Optional<String> optionalTransaction = getAllowedTransitions(accountId)
                .stream()
                .filter(t -> t.equalsIgnoreCase(transaction))
                .findAny();
        if (optionalTransaction.isEmpty()){
            throw new ApplicationException(Errors.ACCOUNT_CANT_MAKE_TRANSACTION, Map.of("id", accountId));
        }
        return transactionMap.get(optionalTransaction.get());
    }
    private Transfer retrieveTransfer(Long id){
        return transferRepository
                .findById(id)
                .orElseThrow(() -> new ApplicationException(Errors.ACCOUNT_NOT_FOUND,
                        Map.of("id", id)));
    }
    private Transfer updateStatus(Transfer account, Transition<TransferDto> transition, TransferStatus targetStatus) {
        log.trace("Transfer with id {} made transition {} and arrived to status {}",
                account.getId(), transition, targetStatus);
        TransferStatus transferStatus = account.getTransferStatus();
        account.setTransferStatus(targetStatus);
        final Transfer updateTransfer = transferRepository.save(account);
        final TransferDto transferDto = modelMapper.modelMapper().map(account, TransferDto.class);
        eventPublisher.publishEvent(new TransactionTransitionEvent(this, transferDto, transferStatus, transition.getName()));
        return updateTransfer;
    }

}
