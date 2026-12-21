package com.saga.state.outbox;

import com.saga.state.outbox.event.TransferEvent;
import com.saga.state.outbox.event.TransferEventFactory;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Records that a transfer entered a status. It only joins the caller's transaction and refuses to run
 * without one: an outbox row committed on its own would defeat the pattern.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    /** Deliberately not the web layer's mapper: its configuration must not change the event contract. */
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final OutboxEventRepository outboxEventRepository;
    private final TransferEventFactory eventFactory;

    /** @param previousStatus {@code null} if the transfer has just been created */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(TransferDto transfer, TransferStatus previousStatus) {
        TransferEvent event = eventFactory.create(transfer, previousStatus);
        outboxEventRepository.save(OutboxEvent.pending(event, objectMapper.writeValueAsString(event)));
    }
}
