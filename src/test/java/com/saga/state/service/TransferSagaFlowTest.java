package com.saga.state.service;

import com.saga.state.config.ModelMapperConfig;
import com.saga.state.domain.Transfer;
import com.saga.state.errors.ApplicationException;
import com.saga.state.errors.BankUnavailableException;
import com.saga.state.errors.Errors;
import com.saga.state.event.TransactionTransitionEvent;
import com.saga.state.outbox.OutboxWriter;
import com.saga.state.repository.TransferRepository;
import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.rest.mock.BankTransactionDto;
import com.saga.state.service.transaction.DecreaseAccountSourceBalance;
import com.saga.state.service.transaction.IncreaseSourceAccountBalance;
import com.saga.state.service.transaction.IncreaseTargetAccountBalance;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs the real orchestrator, step executor and the three real transitions end to end,
 * with an in-memory repository and a scriptable fake bank.
 */
class TransferSagaFlowTest {

    private static final String KEY = "key-1";

    private FakeBank bank;
    private OutboxWriter outbox;
    private Map<Long, Transfer> store;
    private List<TransactionTransitionEvent> events;
    private TransferService transferService;

    @BeforeEach
    void setUp() {
        bank = new FakeBank();
        outbox = mock(OutboxWriter.class);
        store = new HashMap<>();
        events = new ArrayList<>();
        ModelMapper modelMapper = new ModelMapperConfig().modelMapper();

        TransferRepository repository = inMemoryRepository(store);
        ApplicationEventPublisher publisher = event -> events.add((TransactionTransitionEvent) event);
        TransitionService transitionService = new TransitionServiceImpl(
                repository, modelMapper, publisher,
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                List.of(new DecreaseAccountSourceBalance(bank),
                        new IncreaseTargetAccountBalance(bank),
                        new IncreaseSourceAccountBalance(bank)));
        transferService = new TransferServiceImpl(repository, new TransferSagaRunner(transitionService), modelMapper,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), outbox);
    }

    @Test
    void happyPathDebitsSourceThenCreditsTargetAndCompletes() {
        TransferDto result = transferService.transfer(KEY, request("100"));

        assertEquals(TransferStatus.COMPLETED, result.getTransferStatus());
        assertEquals(List.of(
                        call("decrease_source_balance", "1234", "-100"),
                        call("increase_target_balance", "1235", "100")),
                bank.summary());
        assertEquals(List.of(TransferStatus.CREATED, TransferStatus.SOURCE_BALANCE_DECREASED),
                events.stream().map(TransactionTransitionEvent::getPreviousStatus).toList());
        assertEquals(TransferStatus.COMPLETED, events.get(1).getTransfer().getTransferStatus());
    }

    @Test
    void rejectedDebitFailsTheTransferWithoutCompensation() {
        bank.reject(TransitionType.DECREASE_SOURCE_BALANCE);

        TransferDto result = transferService.transfer(KEY, request("100"));

        assertEquals(TransferStatus.FAILED, result.getTransferStatus());
        assertEquals(1, bank.calls.size(), "no money moved, so nothing may be refunded");
    }

    @Test
    void rejectedCreditRefundsTheSourceAndEndsCompensated() {
        bank.reject(TransitionType.INCREASE_TARGET_BALANCE);

        TransferDto result = transferService.transfer(KEY, request("100"));

        assertEquals(TransferStatus.COMPENSATED, result.getTransferStatus());
        assertEquals(List.of(
                        call("decrease_source_balance", "1234", "-100"),
                        call("increase_target_balance", "1235", "100"),
                        call("increase_source_balance", "1234", "100")),
                bank.summary());
    }

    @Test
    void retryingACompletedTransferDoesNotTouchTheBankAgain() {
        TransferDto first = transferService.transfer(KEY, request("100"));
        int callsAfterFirst = bank.calls.size();

        TransferDto second = transferService.transfer(KEY, request("100.00"));

        assertEquals(first.getId(), second.getId());
        assertEquals(TransferStatus.COMPLETED, second.getTransferStatus());
        assertEquals(callsAfterFirst, bank.calls.size());
        assertEquals(1, store.size());
        verify(outbox, times(1)).append(any(), isNull());
    }

    @Test
    void unknownBankOutcomeLeavesStatusUntouchedAndRetryResumesWithoutRepeatingTheDebit() {
        bank.unavailable(TransitionType.INCREASE_TARGET_BALANCE);

        assertThrows(BankUnavailableException.class, () -> transferService.transfer(KEY, request("100")));
        Transfer persisted = store.values().iterator().next();
        assertEquals(TransferStatus.SOURCE_BALANCE_DECREASED, persisted.getTransferStatus());

        bank.recover();
        TransferDto resumed = transferService.transfer(KEY, request("100"));

        assertEquals(TransferStatus.COMPLETED, resumed.getTransferStatus());
        assertEquals(1, bank.countOf(TransitionType.DECREASE_SOURCE_BALANCE), "debit must not be repeated");
        assertEquals(2, bank.countOf(TransitionType.INCREASE_TARGET_BALANCE), "failed attempt + retry");
        assertEquals(bank.idempotencyIdsOf(TransitionType.INCREASE_TARGET_BALANCE).get(0),
                bank.idempotencyIdsOf(TransitionType.INCREASE_TARGET_BALANCE).get(1),
                "a retry must reuse the same bank idempotency id");
    }

    @Test
    void rejectedRefundKeepsTheTransferInCompensatingForManualIntervention() {
        bank.reject(TransitionType.INCREASE_TARGET_BALANCE);
        bank.reject(TransitionType.INCREASE_SOURCE_BALANCE);

        assertThrows(IllegalStateException.class, () -> transferService.transfer(KEY, request("100")));

        assertEquals(TransferStatus.COMPENSATING, store.values().iterator().next().getTransferStatus());
    }

    @Test
    void sameKeyWithDifferentRequestIsRejected() {
        transferService.transfer(KEY, request("100"));

        ApplicationException e = assertThrows(ApplicationException.class,
                () -> transferService.transfer(KEY, request("999")));

        assertEquals(Errors.IDEMPOTENCY_KEY_CONFLICT, e.getError());
    }

    @Test
    void invalidRequestsNeverReachTheBank() {
        TransferRequestDto negative = request("-5");
        TransferRequestDto zero = request("0");
        TransferRequestDto sameAccount = request("5");
        sameAccount.setDestinationIban("1234");
        TransferRequestDto noAmount = request("5");
        noAmount.setAmount(null);

        for (TransferRequestDto bad : List.of(negative, zero, sameAccount, noAmount)) {
            ApplicationException e = assertThrows(ApplicationException.class, () -> transferService.transfer(KEY, bad));
            assertEquals(Errors.INVALID_TRANSFER_REQUEST, e.getError());
        }
        assertThrows(ApplicationException.class, () -> transferService.transfer(" ", request("5")));
        assertTrue(bank.calls.isEmpty());
        assertTrue(store.isEmpty());
    }

    @Test
    void stepNotAllowedInCurrentStatusIsRefused() {
        transferService.transfer(KEY, request("100"));
        Long id = store.values().iterator().next().getId();
        TransitionService transitionService = new TransitionServiceImpl(
                inMemoryRepository(store), new ModelMapperConfig().modelMapper(), e -> { },
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                List.of(new DecreaseAccountSourceBalance(bank),
                        new IncreaseTargetAccountBalance(bank),
                        new IncreaseSourceAccountBalance(bank)));

        ApplicationException e = assertThrows(ApplicationException.class,
                () -> transitionService.apply(id, TransitionType.DECREASE_SOURCE_BALANCE));

        assertEquals(Errors.ACCOUNT_CANT_MAKE_TRANSACTION, e.getError());
        assertEquals(List.of(), transitionService.getAllowedTransitions(id));
    }

    @Test
    void startupFailsFastWhenAStepHasNoImplementationOrTwo() {
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        ModelMapper mapper = new ModelMapperConfig().modelMapper();
        TransferRepository repository = inMemoryRepository(store);

        assertThrows(IllegalStateException.class, () -> new TransitionServiceImpl(
                repository, mapper, e -> { }, tx, List.of(new DecreaseAccountSourceBalance(bank))));
        assertThrows(IllegalStateException.class, () -> new TransitionServiceImpl(
                repository, mapper, e -> { }, tx,
                List.of(new DecreaseAccountSourceBalance(bank), new DecreaseAccountSourceBalance(bank),
                        new IncreaseTargetAccountBalance(bank), new IncreaseSourceAccountBalance(bank))));
    }

    // ---------------------------------------------------------------- helpers

    private static TransferRequestDto request(String amount) {
        TransferRequestDto dto = new TransferRequestDto();
        dto.setAmount(new BigDecimal(amount));
        dto.setSourceIban("1234");
        dto.setDestinationIban("1235");
        return dto;
    }

    private static String call(String step, String iban, String amount) {
        return step + " " + iban + " " + amount;
    }

    private static TransferRepository inMemoryRepository(Map<Long, Transfer> store) {
        AtomicLong ids = new AtomicLong();
        TransferRepository repository = mock(TransferRepository.class);
        when(repository.findById(anyLong())).thenAnswer(i -> Optional.ofNullable(store.get(i.<Long>getArgument(0))));
        when(repository.findByIdempotencyKey(anyString())).thenAnswer(i -> store.values().stream()
                .filter(t -> t.getIdempotencyKey().equals(i.getArgument(0))).findFirst());
        when(repository.saveAndFlush(any(Transfer.class))).thenAnswer(i -> save(store, ids, i.getArgument(0)));
        when(repository.save(any(Transfer.class))).thenAnswer(i -> save(store, ids, i.getArgument(0)));
        return repository;
    }

    private static Transfer save(Map<Long, Transfer> store, AtomicLong ids, Transfer transfer) {
        if (transfer.getId() == null) {
            transfer.setId(ids.incrementAndGet());
        }
        store.put(transfer.getId(), transfer);
        return transfer;
    }

    /** Scriptable bank: records every call and answers per step type. */
    private static class FakeBank extends TransferServiceHttpCall {

        final List<BankTransactionDto> calls = new ArrayList<>();
        private final Set<TransitionType> rejecting = EnumSet.noneOf(TransitionType.class);
        private final Set<TransitionType> unavailable = EnumSet.noneOf(TransitionType.class);

        FakeBank() {
            super(URI.create("http://unused.invalid"), BankRetryProperties.disabled(), new SimpleMeterRegistry());
        }

        void reject(TransitionType type) {
            rejecting.add(type);
        }

        void unavailable(TransitionType type) {
            unavailable.add(type);
        }

        void recover() {
            unavailable.clear();
        }

        @Override
        public BankOutcome executeHttpCall(BankTransactionDto dto) {
            calls.add(dto);
            TransitionType type = typeOf(dto);
            if (unavailable.contains(type)) {
                throw new BankUnavailableException("simulated outage");
            }
            return rejecting.contains(type) ? BankOutcome.REJECTED : BankOutcome.ACCEPTED;
        }

        List<String> summary() {
            return calls.stream()
                    .map(c -> typeOf(c).name().toLowerCase(Locale.ROOT) + " " + c.getIban() + " "
                            + c.getAmount().stripTrailingZeros().toPlainString())
                    .toList();
        }

        long countOf(TransitionType type) {
            return calls.stream().filter(c -> typeOf(c) == type).count();
        }

        List<String> idempotencyIdsOf(TransitionType type) {
            return calls.stream().filter(c -> typeOf(c) == type).map(BankTransactionDto::getIdempotencyId).toList();
        }

        private static TransitionType typeOf(BankTransactionDto dto) {
            String id = dto.getIdempotencyId();
            return TransitionType.valueOf(id.substring(id.lastIndexOf(':') + 1).toUpperCase(Locale.ROOT));
        }
    }
}
