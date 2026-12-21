package com.saga.state.outbox;

import com.saga.state.outbox.event.TransferEvent;
import com.saga.state.outbox.event.TransferEventFactory;
import com.saga.state.repository.TransferRepository;
import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.service.BankOutcome;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferService;
import com.saga.state.service.TransferServiceHttpCall;
import com.saga.state.service.TransferStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNotNull;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

/**
 * "Status and event are committed together or not at all" can only be shown on a real database.
 * Needs an empty, throwaway Postgres, see {@code TransferRepositoryPostgresTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {"saga.recovery.enabled=false", "outbox.enabled=false"})
@EnabledIfEnvironmentVariable(named = "SAGA_IT_DB_URL", matches = ".+")
class OutboxAtomicityPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SAGA_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("SAGA_IT_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("SAGA_IT_DB_PASSWORD"));
    }

    @Autowired
    private TransferService transferService;
    @Autowired
    private TransferRepository transferRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private OutboxWriter outboxWriter;
    @MockitoSpyBean
    private TransferEventFactory eventFactory;
    @MockitoBean
    private TransferServiceHttpCall bank;

    private boolean ownsTables;

    @BeforeEach
    void requireEmptyTables() {
        ownsTables = transferRepository.count() == 0;
        assumeTrue(ownsTables, "refusing to run against a database that already has transfers");
        outboxEventRepository.deleteAll(); // left behind by other tests of this throwaway database
        when(bank.executeHttpCall(any())).thenReturn(BankOutcome.ACCEPTED);
    }

    @AfterEach
    void cleanUp() {
        if (ownsTables) {
            outboxEventRepository.deleteAll();
            transferRepository.deleteAll();
        }
    }

    @Test
    void everyStatusLeavesExactlyOneEventInOrderAndRetryingAddsNone() {
        TransferDto transfer = transferService.transfer("atomic", request());
        transferService.transfer("atomic", request());

        List<OutboxEvent> events = events();
        assertEquals(List.of("TransferCreated", "SourceDebited", "TransferCompleted"),
                events.stream().map(OutboxEvent::getType).toList());
        ObjectMapper json = new ObjectMapper();
        for (OutboxEvent row : events) {
            TransferEvent message = json.readValue(row.getPayload(), TransferEvent.class);
            assertEquals(row.getEventId(), message.eventId());
            assertEquals(transfer.getId(), row.getAggregateId());
            assertEquals(null, row.getPublishedAt());
            assertEquals(0, row.getAttempts());
        }
    }

    @Test
    void ifTheEventCannotBeStoredTheStatusDoesNotChange() {
        doThrow(new IllegalStateException("outbox broken")).when(eventFactory).create(any(), isNotNull());

        assertThrows(IllegalStateException.class, () -> transferService.transfer("atomic", request()));

        assertEquals(TransferStatus.CREATED, transferRepository.findAll().get(0).getTransferStatus());
        assertEquals(List.of("TransferCreated"), events().stream().map(OutboxEvent::getType).toList());
    }

    @Test
    void ifTheCreatedEventCannotBeStoredThereIsNoTransfer() {
        doThrow(new IllegalStateException("outbox broken")).when(eventFactory).create(any(), isNull());

        assertThrows(IllegalStateException.class, () -> transferService.transfer("atomic", request()));

        assertEquals(0, transferRepository.count());
        assertEquals(List.of(), events());
    }

    @Test
    void theWriterRefusesToRunOutsideATransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> outboxWriter.append(new TransferDto(), null));
    }

    private List<OutboxEvent> events() {
        return outboxEventRepository.findAll(Sort.by("id"));
    }

    private static TransferRequestDto request() {
        TransferRequestDto dto = new TransferRequestDto();
        dto.setAmount(BigDecimal.TEN);
        dto.setSourceIban("1234");
        dto.setDestinationIban("1235");
        return dto;
    }
}
