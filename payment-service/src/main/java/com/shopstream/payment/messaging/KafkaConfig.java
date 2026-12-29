package com.shopstream.payment.messaging;

import com.shopstream.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

/** Topics, and what to do when a message fails. @EnableResilientMethods switches on @Retryable. */
@Configuration
@EnableScheduling
@EnableResilientMethods
public class KafkaConfig {

    // The Inventory service owns this topic. We declare it too, so it does not matter which service starts first.
    @Bean
    NewTopic inventoryEvents() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic inventoryEventsDeadLetters() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS_DLT).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    // and the same for the Order service
    @Bean
    NewTopic orderEvents() {
        return TopicBuilder.name(Topics.ORDER_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic orderEventsDeadLetters() {
        return TopicBuilder.name(Topics.ORDER_EVENTS_DLT).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    // our own topic: PaymentCompleted and PaymentFailed
    @Bean
    NewTopic paymentEvents() {
        return TopicBuilder.name(Topics.PAYMENT_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    /** Try again after about 1, 2 and 4 seconds. Still failing: move the message to the dead-letter topic. */
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafka) {
        var deadLetters = new DeadLetterPublishingRecoverer(kafka,
                (message, error) -> new TopicPartition(message.topic() + ".DLT", message.partition()));

        var waits = new ExponentialBackOff(1000, 2);
        waits.setMaxAttempts(3);
        waits.setJitter(200); // up to 0.2 s earlier or later, so many retries do not hit at the same moment

        var handler = new DefaultErrorHandler(deadLetters, waits);
        // a message that is not valid JSON will never become valid, so do not retry it
        handler.addNotRetryableExceptions(JacksonException.class);
        return handler;
    }
}
