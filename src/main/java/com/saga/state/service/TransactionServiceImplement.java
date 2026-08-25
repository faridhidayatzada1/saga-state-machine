package com.saga.state.service;

import com.saga.state.config.ModelMapperConfig;
import com.saga.state.domain.Transaction;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.Errors;
import com.saga.state.event.TransactionTransitionEvent;
import com.saga.state.repository.TransactionRepository;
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
public class TransactionServiceImplement implements TransactionService<TransferDto> {

    private final TransactionRepository transactionRepository;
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
    public TransferDto transaction(Long id, String transStr) {
       validateTransaction(transStr);
       Transaction account = retrieveAccount(id);
       final Transition<TransferDto> transaction = getTransaction(id, transStr);
       TransferStatus transferStatus = transaction.applyProcessing(modelMapper.modelMapper().map(account, TransferDto.class));
       final Transaction updatedTransaction = updateStatus(account, transaction, transferStatus);

       return modelMapper.modelMapper().map(updatedTransaction, TransferDto.class);
    }



    public boolean validateTransaction(String transaction){

        final boolean contains =  transactionMap.keySet().contains(transaction);
        if (!contains){
            throw new ApplicationException(Errors.INVALID_ACCOUNT_STATUS, Map.of("transaction", transaction));
        }
        return false;
    }

    @Override
    public List<String> getAllowedTransitions(Long id) {
        return retrieveAccount(id).getTransferStatus().getTransactions();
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
    private Transaction retrieveAccount(Long id){
        return transactionRepository
                .findById(id)
                .orElseThrow(() -> new ApplicationException(Errors.ACCOUNT_NOT_FOUND,
                        Map.of("id", id)));
    }
    private Transaction updateStatus(Transaction account, Transition<TransferDto> transaction, TransferStatus targetStatus) {
        log.trace("Updating account status for account {} to transaction {}: {}", account.getId(), transaction, targetStatus);
        TransferStatus transferStatus = account.getTransferStatus();
        account.setTransferStatus(targetStatus);
        final Transaction updateTransaction = transactionRepository.save(account);
        final TransferDto transferDto = modelMapper.modelMapper().map(account, TransferDto.class);
        eventPublisher.publishEvent(new TransactionTransitionEvent(this, transferDto, transferStatus, transaction.getName()));
        return updateTransaction;
    }

}
