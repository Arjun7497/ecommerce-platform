package com.ecommerce.notification.unit;

import com.ecommerce.notification.config.NotificationProperties;
import com.ecommerce.notification.event.OrderCreatedEvent;
import com.ecommerce.notification.event.OrderStatusChangedEvent;
import com.ecommerce.notification.service.EmailNotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailNotificationServiceTest {

    @Mock JavaMailSender mailSender;

    private EmailNotificationService service() {
        return new EmailNotificationService(mailSender,
                new NotificationProperties(List.of("a@x.com", "b@x.com"), "from@x.com"));
    }

    private SimpleMailMessage captured() {
        ArgumentCaptor<SimpleMailMessage> c = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(c.capture());
        return c.getValue();
    }

    @Test
    void orderCreatedSendsMailToConfiguredRecipients() {
        UUID id = UUID.randomUUID();
        service().notifyOrderCreated(new OrderCreatedEvent(id, UUID.randomUUID(), new BigDecimal("42.50"), List.of()));

        SimpleMailMessage m = captured();
        assertThat(m.getTo()).containsExactly("a@x.com", "b@x.com");
        assertThat(m.getFrom()).isEqualTo("from@x.com");
        assertThat(m.getSubject()).contains(id.toString());
        assertThat(m.getText()).contains("42.50");
    }

    @Test
    void statusChangeSendsMailWithTransition() {
        service().notifyOrderStatusChanged(
                new OrderStatusChangedEvent(UUID.randomUUID(), UUID.randomUUID(), "PENDING", "SHIPPED"));

        SimpleMailMessage m = captured();
        assertThat(m.getSubject()).contains("SHIPPED");
        assertThat(m.getText()).contains("PENDING -> SHIPPED");
    }
}
