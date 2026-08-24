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
public class TransactionServiceImplement implements TransactionService<TransactionDto> {

    private final TransactionRepository transactionRepository;
    private final ModelMapperConfig modelMapper;
    private final List<Transition<TransactionDto>> transitions; // ← Spring inject edir
    private final ApplicationEventPublisher eventPublisher;

    // transactionMap artıq field deyil
    private Map<String, Transition<TransactionDto>> transactionMap;
    @PostConstruct
    public void init() {
        this.transactionMap = transitions.stream()
                .collect(Collectors.toMap(Transition::getName, t -> t));
    }

    @Override
    @Transactional
    public TransactionDto transaction(Long id, String transStr) {
       validateTransaction(transStr);
       Transaction account = retrieveAccount(id);
       final Transition<TransactionDto> transaction = getTransaction(id, transStr);
       transaction.applyProcessing(modelMapper.modelMapper().map(account, TransactionDto.class));
       final Transaction updatedTransaction = updateStatus(account, transaction, transaction.getTargetStatus());

       return modelMapper.modelMapper().map(updatedTransaction, TransactionDto.class);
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
        return retrieveAccount(id).getAccountStatus().getTransactions();
    }

    private Transition<TransactionDto> getTransaction(Long accountId, String transaction){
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
    private Transaction updateStatus(Transaction account, Transition<TransactionDto> transaction, AccountStatus targetStatus) {
        log.trace("Updating account status for account {} to transaction {}: {}", account.getId(), transaction, targetStatus);
        AccountStatus accountStatus  = account.getAccountStatus();
        account.setAccountStatus(targetStatus);
        final Transaction updateTransaction = transactionRepository.save(account);
        final TransactionDto transactionDto = modelMapper.modelMapper().map(account, TransactionDto.class);
        eventPublisher.publishEvent(new TransactionTransitionEvent(this, transactionDto, accountStatus, transaction.getName()));
        return updateTransaction;
    }

}
