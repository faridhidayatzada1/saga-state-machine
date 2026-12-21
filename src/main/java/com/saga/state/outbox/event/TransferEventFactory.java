package com.saga.state.outbox.event;

import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TransferEventFactory {

    private final Clock clock;

    /**
     * @param transfer       the transfer, already carrying the status it has entered
     * @param previousStatus the status it left, {@code null} if it has just been created
     */
    public TransferEvent create(TransferDto transfer, TransferStatus previousStatus) {
        TransferStatus status = transfer.getTransferStatus();
        return new TransferEvent(
                UUID.randomUUID(),
                TransferEventType.forStatus(status).wireName(),
                TransferEvent.CURRENT_VERSION,
                transfer.getId(),
                clock.instant(),
                new TransferEventPayload(
                        transfer.getIdempotencyKey(),
                        status.name(),
                        previousStatus == null ? null : previousStatus.name(),
                        transfer.getAmount().stripTrailingZeros().toPlainString(),
                        IbanMask.mask(transfer.getSourceIban()),
                        IbanMask.mask(transfer.getTargetIban())));
    }
}
