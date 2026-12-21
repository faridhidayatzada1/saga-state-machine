package com.saga.state.outbox;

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

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    /** Lock timeout value that JPA/Hibernate translate to {@code SKIP LOCKED}. */
    String SKIP_LOCKED = "-2";

    /**
     * The events that may be published now, oldest first, row-locked until the surrounding
     * transaction ends.
     * <p>
     * Only the <b>head</b> of each aggregate qualifies, i.e. its oldest unpublished event. A later
     * event stays invisible while an earlier one is unpublished, whether that one is being sent,
     * backing off or locked by another worker. This keeps the order per transfer across instances,
     * and a failing event holds back only its own transfer.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    @Query("""
            select e from OutboxEvent e
            where e.publishedAt is null
              and (e.nextAttemptAt is null or e.nextAttemptAt <= :now)
              and not exists (select 1 from OutboxEvent earlier
                              where earlier.aggregateId = e.aggregateId
                                and earlier.publishedAt is null
                                and earlier.id < e.id)
            order by e.id
            """)
    List<OutboxEvent> findPublishable(@Param("now") Instant now, Limit limit);

    /** Hides events from {@link #findPublishable} until {@code until}. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update OutboxEvent e set e.nextAttemptAt = :until where e.id in :ids")
    int leaseUntil(@Param("ids") Collection<Long> ids, @Param("until") Instant until);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update OutboxEvent e set e.publishedAt = :at, e.nextAttemptAt = null, e.lastError = null where e.id in :ids")
    int markPublished(@Param("ids") Collection<Long> ids, @Param("at") Instant at);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update OutboxEvent e
            set e.attempts = :attempts, e.nextAttemptAt = :nextAttemptAt, e.lastError = :lastError
            where e.id = :id and e.publishedAt is null
            """)
    int recordFailure(@Param("id") Long id, @Param("attempts") int attempts,
                      @Param("nextAttemptAt") Instant nextAttemptAt, @Param("lastError") String lastError);

    /** Gives back leased events that were not even tried. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update OutboxEvent e set e.nextAttemptAt = null where e.id in :ids and e.publishedAt is null")
    int release(@Param("ids") Collection<Long> ids);

    /**
     * Deletes up to {@code limit} events published before {@code publishedBefore}. Unpublished events
     * are never touched, whatever their age.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            delete from outbox_event where id in (
                select id from outbox_event where published_at < :publishedBefore limit :limit)
            """, nativeQuery = true)
    int deletePublished(@Param("publishedBefore") Instant publishedBefore, @Param("limit") int limit);

    long countByPublishedAtIsNull();

    /** When the longest waiting unpublished event happened, or {@code null} if nothing is waiting. */
    @Query("select min(e.occurredAt) from OutboxEvent e where e.publishedAt is null")
    Instant oldestUnpublished();
}
