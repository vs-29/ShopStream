package com.shopstream.order.messaging;

import com.shopstream.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

/** Topics, what to do when a message fails, and the switch for @Scheduled. */
@Configuration
@EnableScheduling
public class KafkaConfig {

    @Bean
    NewTopic orderEvents() {
        return TopicBuilder.name(Topics.ORDER_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    // The Inventory service owns this topic. We declare it too, so it does not matter which service starts first.
    @Bean
    NewTopic inventoryEvents() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic inventoryEventsDeadLetters() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS_DLT).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    // and the same for the Payment service
    @Bean
    NewTopic paymentEvents() {
        return TopicBuilder.name(Topics.PAYMENT_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic paymentEventsDeadLetters() {
        return TopicBuilder.name(Topics.PAYMENT_EVENTS_DLT).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    // and the same for the Delivery service
    @Bean
    NewTopic deliveryEvents() {
        return TopicBuilder.name(Topics.DELIVERY_EVENTS).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic deliveryEventsDeadLetters() {
        return TopicBuilder.name(Topics.DELIVERY_EVENTS_DLT).partitions(Topics.PARTITIONS).replicas(1).build();
    }

    /** Same as in Inventory: try again after about 1, 2 and 4 seconds, then move it to the dead-letter topic. */
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafka) {
        var deadLetters = new DeadLetterPublishingRecoverer(kafka,
                (message, error) -> new TopicPartition(message.topic() + ".DLT", message.partition()));

        var waits = new ExponentialBackOff(1000, 2);
        waits.setMaxAttempts(3);
        waits.setJitter(200);

        var handler = new DefaultErrorHandler(deadLetters, waits);
        handler.addNotRetryableExceptions(JacksonException.class);
        return handler;
    }
}
