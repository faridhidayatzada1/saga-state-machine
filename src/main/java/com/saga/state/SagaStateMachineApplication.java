package com.saga.state;

import com.saga.state.domain.Transfer;
import com.saga.state.repository.TransferRepository;
import com.saga.state.service.TransferStatus;
import com.saga.state.service.TransitionServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.UUID;

@Slf4j
@SpringBootApplication
@RequiredArgsConstructor
public class SagaStateMachineApplication implements CommandLineRunner {

    private final TransferRepository transferRepository;
    private final TransitionServiceImpl transitionService;

    public static void main(String[] args) {
        SpringApplication.run(SagaStateMachineApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        Transfer transfer = new Transfer();
        transfer.setSourceIban("1234");
        transfer.setTargetIban("1235");
        transfer.setAmount(200.0);
        transfer.setIdempotencyKey(UUID.randomUUID().toString());
        transfer.setTransferStatus(TransferStatus.IN_PROGRESS);
        transferRepository.save(transfer);
        log.info("Transfer.getId "+transfer.getId());
//        transitionService.transaction(transfer.getId(), "decrease-source-balance");
//        transitionService.transaction(transfer.getId(), "increase-source-balance");

        transitionService.transaction(transfer.getId(), "decrease-source-balance");
        transitionService.transaction(transfer.getId(), "increase-target-account-balance");
     }
}
