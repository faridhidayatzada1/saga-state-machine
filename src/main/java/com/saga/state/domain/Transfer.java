package com.saga.state.domain;

import com.saga.state.service.TransferStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Persistent state of one transfer saga.
 * <p>
 * {@code idempotencyKey} is unique: it is what makes {@code PUT /v1/transfer/{key}} safe to retry.
 * {@code version} protects the row from lost updates when two workers advance the same saga.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "transfer",
        uniqueConstraints = @UniqueConstraint(name = "uk_transfer_idempotency_key", columnNames = "idempotency_key"))
public class Transfer {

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

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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
