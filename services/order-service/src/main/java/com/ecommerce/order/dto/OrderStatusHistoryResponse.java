package com.ecommerce.order.dto;

import com.ecommerce.order.model.Order;

import java.time.LocalDateTime;

public record OrderStatusHistoryResponse(
        Order.OrderStatus fromStatus,
        Order.OrderStatus toStatus,
        LocalDateTime changedAt) {
}
