package com.saga.state.repository;

import com.saga.state.domain.Transfer;
import com.saga.state.service.TransferStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TransferRepository extends JpaRepository<Transfer, Long> {

    /** Lock timeout value that JPA/Hibernate translate to {@code SKIP LOCKED}. */
    String SKIP_LOCKED = "-2";

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    /**
     * Finds stuck transfers the caller may resume, oldest first, and row-locks them until the
     * surrounding transaction ends. Rows already locked by another worker are skipped instead of
     * waited for, so parallel instances receive disjoint batches.
     * <p>
     * Must be called inside a transaction. The lock only covers the selection: to keep the transfers
     * after commit the caller has to lease them by setting {@code nextAttemptAt}.
     *
     * @param statuses      statuses that still need work, normally {@link TransferStatus#nonTerminal()}
     * @param updatedBefore only transfers that have not changed since this moment (protects live requests)
     * @param now           transfers leased or backing off beyond this moment are left alone
     * @param limit         maximum batch size
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    @Query("""
            select t from Transfer t
            where t.transferStatus in :statuses
              and t.updatedAt < :updatedBefore
              and (t.nextAttemptAt is null or t.nextAttemptAt <= :now)
            order by t.updatedAt, t.id
            """)
    List<Transfer> findClaimable(@Param("statuses") Collection<TransferStatus> statuses,
                                 @Param("updatedBefore") Instant updatedBefore,
                                 @Param("now") Instant now,
                                 Limit limit);

    /**
     * Leases transfers: {@link #findClaimable} ignores them until {@code until}.
     * <p>
     * A bulk update on purpose: it leaves {@code updatedAt} (time of the last real progress) and
     * {@code version} untouched.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Transfer t set t.nextAttemptAt = :until where t.id in :ids")
    int leaseUntil(@Param("ids") Collection<Long> ids, @Param("until") Instant until);

    /**
     * Stores the result of a failed recovery attempt. Applies only while the transfer is still in
     * {@code status}: if someone moved it on meanwhile, the failure is obsolete and nothing is written.
     * Like {@link #leaseUntil}, leaves {@code updatedAt} and {@code version} untouched.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Transfer t
            set t.attempts = :attempts, t.nextAttemptAt = :nextAttemptAt, t.lastError = :lastError,
                t.attentionRequired = :attentionRequired
            where t.id = :id and t.transferStatus = :status
            """)
    int recordFailure(@Param("id") Long id,
                      @Param("status") TransferStatus status,
                      @Param("attempts") int attempts,
                      @Param("nextAttemptAt") Instant nextAttemptAt,
                      @Param("lastError") String lastError,
                      @Param("attentionRequired") boolean attentionRequired);

    /** Transfers in {@code status} that have made no progress since {@code updatedBefore}. */
    long countByTransferStatusAndUpdatedAtBefore(TransferStatus status, Instant updatedBefore);

    /** Flagged transfers that are still unresolved. */
    long countByTransferStatusInAndAttentionRequiredTrue(Collection<TransferStatus> statuses);
}
