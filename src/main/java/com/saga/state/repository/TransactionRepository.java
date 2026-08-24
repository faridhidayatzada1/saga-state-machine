package com.saga.state.repository;

import com.saga.state.domain.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Transaction, Long> {
}
