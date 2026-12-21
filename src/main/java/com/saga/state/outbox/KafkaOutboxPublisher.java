package com.saga.state.outbox;

import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * Publishes to Kafka. The key is the transfer id, so all events of a transfer land in one partition and
 * keep their order. {@code eventId} and {@code type} are also headers, so consumers can deduplicate and
 * filter without parsing the body.
 */
@Component
@RequiredArgsConstructor
public class KafkaOutboxPublisher implements OutboxPublisher {

    static final String EVENT_ID_HEADER = "eventId";
    static final String EVENT_TYPE_HEADER = "eventType";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxProperties properties;

    @Override
    public CompletableFuture<?> publish(OutboxEvent event) {
        ProducerRecord<String, String> record = new ProducerRecord<>(
                properties.topic(), String.valueOf(event.getAggregateId()), event.getPayload());
        record.headers().add(EVENT_ID_HEADER, event.getEventId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EVENT_TYPE_HEADER, event.getType().getBytes(StandardCharsets.UTF_8));
        return kafkaTemplate.send(record);
    }
}
