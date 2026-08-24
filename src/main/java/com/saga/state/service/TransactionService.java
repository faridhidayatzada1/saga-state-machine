package com.saga.state.service;

import java.util.List;

public interface TransactionService<T> {

    T transaction (Long id, String transaction);

    List<String> getAllowedTransitions(Long id);
}
