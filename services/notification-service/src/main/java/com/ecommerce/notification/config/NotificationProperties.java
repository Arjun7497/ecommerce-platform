package com.ecommerce.notification.config;

import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties(prefix = "notification")
public record NotificationProperties(@NotEmpty List<String> recipient, String from) {}
