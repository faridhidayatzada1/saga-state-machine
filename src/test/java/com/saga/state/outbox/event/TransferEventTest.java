package com.saga.state.outbox.event;

import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TransferEventTest {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

    private final TransferEventFactory factory = new TransferEventFactory(Clock.fixed(NOW, ZoneOffset.UTC));
    private final ObjectMapper json = new ObjectMapper();

    /** The contract: a change that makes this fail is a change consumers will see. */
    @Test
    void jsonFormIsStable() {
        TransferEvent event = factory.create(transfer(TransferStatus.COMPLETED),
                TransferStatus.SOURCE_BALANCE_DECREASED);

        JsonNode expected = json.readTree("""
                {
                  "eventId": "%s",
                  "type": "TransferCompleted",
                  "version": 1,
                  "transferId": 42,
                  "occurredAt": "2026-01-02T03:04:05Z",
                  "payload": {
                    "idempotencyKey": "tr-1",
                    "status": "COMPLETED",
                    "previousStatus": "SOURCE_BALANCE_DECREASED",
                    "amount": "1500",
                    "sourceIban": "****0001",
                    "targetIban": "****0002"
                  }
                }
                """.formatted(event.eventId()));

        assertEquals(expected, json.readTree(json.writeValueAsString(event)));
    }

    @Test
    void readsBackWhatItWrote() {
        TransferEvent event = factory.create(transfer(TransferStatus.CREATED), null);

        assertEquals(event, json.readValue(json.writeValueAsString(event), TransferEvent.class));
    }

    @Test
    void everyStatusHasItsOwnEvent() {
        assertEquals(TransferStatus.values().length, Arrays.stream(TransferStatus.values())
                .map(status -> TransferEventType.forStatus(status).wireName())
                .distinct()
                .count());
    }

    @Test
    void everyEventHasItsOwnId() {
        assertNotEquals(factory.create(transfer(TransferStatus.CREATED), null).eventId(),
                factory.create(transfer(TransferStatus.CREATED), null).eventId());
    }

    @Test
    void fullAccountNumbersNeverLeaveTheService() {
        String message = json.writeValueAsString(factory.create(transfer(TransferStatus.CREATED), null));

        assertFalse(message.contains("AZ21NABZ00000000000000000001"));
        assertFalse(message.contains("AZ21NABZ00000000000000000002"));
    }

    @Test
    void shortAccountNumbersAreAtMostHalfRevealed() {
        assertEquals("****34", IbanMask.mask("1234"));
        assertEquals("****", IbanMask.mask("1"));
        assertEquals("****6789", IbanMask.mask("123456789"));
    }

    private static TransferDto transfer(TransferStatus status) {
        TransferDto dto = new TransferDto();
        dto.setId(42L);
        dto.setIdempotencyKey("tr-1");
        dto.setSourceIban("AZ21NABZ00000000000000000001");
        dto.setTargetIban("AZ21NABZ00000000000000000002");
        dto.setAmount(new BigDecimal("1500.0000"));
        dto.setTransferStatus(status);
        return dto;
    }
}
