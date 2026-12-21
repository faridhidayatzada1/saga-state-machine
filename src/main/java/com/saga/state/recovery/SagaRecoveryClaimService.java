package com.saga.state.recovery;

import com.saga.state.domain.Transfer;
import com.saga.state.repository.TransferRepository;
import com.saga.state.service.TransferStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Claims stuck transfers for this instance in one short transaction: select with {@code SKIP LOCKED},
 * then lease. The row locks end with the commit, the lease keeps other workers away afterwards, so no
 * database lock or connection is held while the saga calls the bank.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(SagaRecoveryProperties.class)
public class SagaRecoveryClaimService {

    private final TransferRepository transferRepository;
    private final TransactionTemplate transactionTemplate;
    private final SagaRecoveryProperties properties;
    private final Clock clock;

    /** @return ids of the claimed transfers, longest stuck first; empty if there is nothing to do */
    public List<Long> claim() {
        return Objects.requireNonNull(transactionTemplate.execute(status -> {
            Instant now = clock.instant();
            List<Long> ids = transferRepository
                    .findClaimable(TransferStatus.nonTerminal(), now.minus(properties.staleAfter()), now,
                            Limit.of(properties.batchSize()))
                    .stream()
                    .map(Transfer::getId)
                    .toList();
            if (!ids.isEmpty()) {
                transferRepository.leaseUntil(ids, now.plus(properties.lease()));
            }
            return ids;
        }));
    }
}
