package com.saga.state.outbox;

import com.saga.state.outbox.event.TransferEvent;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.util.UUID;

/**
 * A message waiting to be published, written in the same database transaction as the change it
 * announces.
 * <p>
 * {@code id} grows in the order events of one transfer happened (its status changes are serialized),
 * which is the order they must be published in. The delivery fields describe how publishing is going;
 * {@code publishedAt == null} means still owed.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@DynamicUpdate
@Table(name = "outbox_event",
        uniqueConstraints = @UniqueConstraint(name = "uk_outbox_event_event_id", columnNames = "event_id"),
        indexes = {
                @Index(name = "ix_outbox_event_published_id", columnList = "published_at, id"),
                @Index(name = "ix_outbox_event_aggregate_id", columnList = "aggregate_id, id")
        })
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    /** The transfer the event is about; also the message key. */
    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private Long aggregateId;

    @Column(nullable = false, updatable = false, length = 64)
    private String type;

    /** The complete message exactly as it will be sent. */
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @ColumnDefault("0")
    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    public static OutboxEvent pending(TransferEvent event, String payload) {
        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.eventId = event.eventId();
        outboxEvent.aggregateId = event.transferId();
        outboxEvent.type = event.type();
        outboxEvent.payload = payload;
        outboxEvent.occurredAt = event.occurredAt();
        return outboxEvent;
    }
}
