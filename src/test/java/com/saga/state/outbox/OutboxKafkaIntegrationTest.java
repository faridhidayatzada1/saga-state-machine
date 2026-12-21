package com.saga.state.outbox;

import com.saga.state.repository.TransferRepository;
import com.saga.state.rest.dto.TransferRequestDto;
import com.saga.state.service.BankOutcome;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferService;
import com.saga.state.service.TransferServiceHttpCall;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * From a transfer to a consumed Kafka message. Needs an empty, throwaway Postgres
 * ({@code SAGA_IT_DB_*}) and a throwaway Kafka ({@code SAGA_IT_KAFKA=host:port}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"saga.recovery.enabled=false", "outbox.interval=100ms"})
@DirtiesContext // its publisher job must not keep draining the database of later tests
@EnabledIfEnvironmentVariable(named = "SAGA_IT_KAFKA", matches = ".+")
@EnabledIfEnvironmentVariable(named = "SAGA_IT_DB_URL", matches = ".+")
class OutboxKafkaIntegrationTest {

    private static final String TOPIC = "it-" + UUID.randomUUID();

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SAGA_IT_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("SAGA_IT_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv("SAGA_IT_DB_PASSWORD"));
        registry.add("spring.kafka.bootstrap-servers", () -> System.getenv("SAGA_IT_KAFKA"));
        registry.add("outbox.topic", () -> TOPIC);
    }

    @Autowired
    private TransferService transferService;
    @Autowired
    private TransferRepository transferRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @MockitoBean
    private TransferServiceHttpCall bank;

    @Test
    void eventsOfATransferArriveInOrderWithItsIdAsKey() throws Exception {
        assumeTrue(transferRepository.count() == 0, "refusing to run against a database that already has transfers");
        outboxEventRepository.deleteAll();
        when(bank.executeHttpCall(any())).thenReturn(BankOutcome.ACCEPTED);
        try {
            TransferRequestDto request = new TransferRequestDto();
            request.setAmount(BigDecimal.TEN);
            request.setSourceIban("1234");
            request.setDestinationIban("1235");
            TransferDto transfer = transferService.transfer("kafka", request);

            List<ConsumerRecord<String, String>> records = consume(3);

            assertEquals(List.of("TransferCreated", "SourceDebited", "TransferCompleted"), records.stream()
                    .map(r -> new String(r.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8))
                    .toList());
            records.forEach(r -> assertEquals(String.valueOf(transfer.getId()), r.key()));
            awaitAllMarkedPublished();
            outboxEventRepository.findAll(Sort.by("id")).forEach(row -> assertNotNull(row.getPublishedAt()));
        } finally {
            outboxEventRepository.deleteAll();
            transferRepository.deleteAll();
        }
    }

    private void awaitAllMarkedPublished() throws InterruptedException {
        for (int i = 0; i < 50 && outboxEventRepository.findAll().stream().anyMatch(e -> e.getPublishedAt() == null); i++) {
            Thread.sleep(100);
        }
    }

    private static List<ConsumerRecord<String, String>> consume(int expected) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, System.getenv("SAGA_IT_KAFKA"),
                ConsumerConfig.GROUP_ID_CONFIG, TOPIC,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(TOPIC));
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (records.size() < expected && System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
            }
        }
        return records;
    }
}
