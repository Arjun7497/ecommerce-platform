package com.ecommerce.notification.event;

import com.ecommerce.notification.service.EmailNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventConsumer {

    private final EmailNotificationService emailService;

    @KafkaListener(
            topics = "${kafka.topics.order-created}",
            properties = "spring.json.value.default.type=com.ecommerce.notification.event.OrderCreatedEvent")
    public void onOrderCreated(OrderCreatedEvent event) {
        log.info("Received order.created for order {}", event.orderId());
        emailService.notifyOrderCreated(event);
    }

    @KafkaListener(
            topics = "${kafka.topics.order-status-changed}",
            properties = "spring.json.value.default.type=com.ecommerce.notification.event.OrderStatusChangedEvent")
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        log.info("Received order.status-changed for order {}", event.orderId());
        emailService.notifyOrderStatusChanged(event);
    }
}
