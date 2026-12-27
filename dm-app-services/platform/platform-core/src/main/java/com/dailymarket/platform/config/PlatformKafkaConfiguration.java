package com.dailymarket.platform.config;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.kafka.EventReader;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * Consumer error handling for every {@code @KafkaListener}:
 * <ul>
 *   <li>transient failures are retried in place with exponential back-off (1 s, 4 s, 16 s);</li>
 *   <li>after that, or immediately for malformed events and 4xx business errors, the record goes to
 *       {@code <topic>.DLT} with the exception in its headers, and the partition moves on;</li>
 *   <li>DLT records alert on-call (consumer lag / DLT size alarms) and can be replayed after a fix.</li>
 * </ul>
 * Idempotency is handled by {@code InboxGuard} (platform-persistence), so redelivery is always safe.
 */
@AutoConfiguration(before = KafkaAutoConfiguration.class)
@ConditionalOnClass(KafkaOperations.class)
public class PlatformKafkaConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PlatformKafkaConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public EventReader eventReader(ObjectMapper mapper) {
        return new EventReader(mapper);
    }

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    public DefaultErrorHandler kafkaErrorHandler(KafkaOperations<?, ?> template,
                                                 @Value("${dm.kafka.retry.attempts:3}") int attempts,
                                                 @Value("${dm.kafka.retry.initial-interval-ms:1000}") long initial) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, ex) -> new TopicPartition(record.topic() + ".DLT", -1));
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(attempts);
        backOff.setInitialInterval(initial);
        backOff.setMultiplier(4.0);
        backOff.setMaxInterval(60_000);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        // malformed payloads and business-rule refusals will not succeed on retry (causes are traversed)
        handler.addNotRetryableExceptions(
                EventReader.MalformedEventException.class, IllegalArgumentException.class, NonRetryableApiException.class);
        handler.setRetryListeners((record, ex, attempt) ->
                log.warn("Event {}-{}@{} failed (attempt {}): {}", record.topic(), record.partition(), record.offset(), attempt, ex.getMessage()));
        return handler;
    }

    /** Thrown by listeners for permanent failures; wraps an ApiException with a 4xx code. */
    public static class NonRetryableApiException extends RuntimeException {
        public NonRetryableApiException(ApiException cause) {
            super(cause.getMessage(), cause);
        }

        public static RuntimeException wrapIfClientError(ApiException ex) {
            return ex.code() != ErrorCode.SERVICE_UNAVAILABLE && ex.code().status().is4xxClientError()
                    ? new NonRetryableApiException(ex) : ex;
        }
    }
}
