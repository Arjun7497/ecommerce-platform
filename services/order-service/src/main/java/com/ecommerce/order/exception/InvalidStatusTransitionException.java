package com.ecommerce.order.exception;

import com.ecommerce.order.model.Order;

public class InvalidStatusTransitionException extends RuntimeException {
    public InvalidStatusTransitionException(Order.OrderStatus from, Order.OrderStatus to) {
        super("Cannot change order status from " + from + " to " + to);
    }
}
