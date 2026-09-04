package com.saga.state.service;

import java.util.List;
import java.util.Optional;

public interface TransactionService<T> {

    Optional<String> transaction (Long id, String transaction);

    List<String> getAllowedTransitions(Long id);
}
