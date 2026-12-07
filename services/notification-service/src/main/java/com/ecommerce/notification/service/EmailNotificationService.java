package com.ecommerce.notification.service;

import com.ecommerce.notification.config.NotificationProperties;
import com.ecommerce.notification.event.OrderCreatedEvent;
import com.ecommerce.notification.event.OrderStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Mail failures propagate to the Kafka error handler, which retries and then skips the record. */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailNotificationService {

    private final JavaMailSender mailSender;
    private final NotificationProperties props;

    public void notifyOrderCreated(OrderCreatedEvent e) {
        int itemCount = e.items() == null ? 0 : e.items().size();
        send("New order created: " + e.orderId(),
                "A new order has been placed.\n\n"
                        + "Order ID:  " + e.orderId() + "\n"
                        + "User ID:   " + e.userId() + "\n"
                        + "Items:     " + itemCount + "\n"
                        + "Total:     " + e.totalAmount() + "\n");
    }

    public void notifyOrderStatusChanged(OrderStatusChangedEvent e) {
        send("Order " + e.orderId() + " is now " + e.newStatus(),
                "An order has been updated.\n\n"
                        + "Order ID:  " + e.orderId() + "\n"
                        + "User ID:   " + e.userId() + "\n"
                        + "Status:    " + e.previousStatus() + " -> " + e.newStatus() + "\n");
    }

    private void send(String subject, String body) {
        SimpleMailMessage msg = new SimpleMailMessage();
        if (props.from() != null && !props.from().isBlank()) {
            msg.setFrom(props.from());
        }
        msg.setTo(props.recipient().toArray(String[]::new));
        msg.setSubject(subject);
        msg.setText(body);
        mailSender.send(msg);
        log.info("Sent notification '{}' to {}", subject, props.recipient());
    }
}
