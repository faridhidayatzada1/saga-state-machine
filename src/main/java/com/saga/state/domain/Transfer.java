package com.saga.state.domain;

import com.saga.state.service.TransferStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Persistent state of one transfer saga.
 * <p>
 * {@code idempotencyKey} is unique: it is what makes {@code PUT /v1/transfer/{key}} safe to retry.
 * {@code version} protects the row from lost updates when two workers advance the same saga.
 * <p>
 * The recovery fields ({@code attempts}, {@code nextAttemptAt}, {@code lastError},
 * {@code attentionRequired}) describe how resuming a stuck saga is going. They never influence which
 * step runs: that is decided by {@code transferStatus} alone.
 * <p>
 * {@code @DynamicUpdate}: a status commit writes only the columns it changed, so it cannot overwrite a
 * lease that the recovery job set concurrently.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@DynamicUpdate
@Table(name = "transfer",
        uniqueConstraints = @UniqueConstraint(name = "uk_transfer_idempotency_key", columnNames = "idempotency_key"),
        indexes = {
                @Index(name = "ix_transfer_status_updated_at", columnList = "transfer_status, updated_at"),
                @Index(name = "ix_transfer_next_attempt_at", columnList = "next_attempt_at")
        })
public class Transfer {

    public static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "source_iban", nullable = false, updatable = false)
    private String sourceIban;

    @Column(name = "target_iban", nullable = false, updatable = false)
    private String targetIban;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "transfer_status", nullable = false, length = 32)
    private TransferStatus transferStatus;

    @Version
    private Long version;

    /** Failed recovery attempts since the saga last made progress; drives the backoff. */
    @ColumnDefault("0")
    @Column(nullable = false)
    private int attempts;

    /** Recovery must not pick the transfer up before this moment (lease or backoff); {@code null} = no restriction. */
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    /** Why the latest recovery attempt failed, cut to {@link #MAX_ERROR_LENGTH}. */
    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    /** Raised for alerting when a saga keeps failing. It does not stop retries. */
    @ColumnDefault("false")
    @Column(name = "attention_required", nullable = false)
    private boolean attentionRequired;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Records real progress of the saga: the new status, and a clean slate for recovery. */
    public void advanceTo(TransferStatus target) {
        transferStatus = target;
        attempts = 0;
        nextAttemptAt = null;
        lastError = null;
        attentionRequired = false;
    }

    public static Transfer create(String idempotencyKey, String sourceIban, String targetIban, BigDecimal amount) {
        Transfer transfer = new Transfer();
        transfer.idempotencyKey = idempotencyKey;
        transfer.sourceIban = sourceIban;
        transfer.targetIban = targetIban;
        transfer.amount = amount;
        transfer.transferStatus = TransferStatus.CREATED;
        return transfer;
    }
}
