package com.shopcentral.notification.messaging;

import com.shopcentral.notification.service.NotificationEventProcessor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class NotificationKafkaConsumer {
    private static final Logger log = LoggerFactory.getLogger(NotificationKafkaConsumer.class);
    private final NotificationEventProcessor processor;

    public NotificationKafkaConsumer(NotificationEventProcessor processor) {
        this.processor = processor;
    }

    @KafkaListener(
            topics = {
                    "${shopcentral.notification.auth-topic}",
                    "${shopcentral.notification.order-topic}"
            },
            groupId = "${shopcentral.notification.consumer-group}"
    )
    public void consume(ConsumerRecord<String, String> record) {
        try {
            processor.process(record.value());
        } catch (RuntimeException exception) {
            log.warn("Notification event processing failed; topic={}, partition={}, offset={}, failure={}",
                    record.topic(), record.partition(), record.offset(), exception.getClass().getSimpleName());
            throw exception;
        }
    }
}
