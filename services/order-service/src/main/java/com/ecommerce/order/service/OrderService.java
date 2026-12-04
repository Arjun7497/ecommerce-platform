package com.ecommerce.order.service;

import com.ecommerce.order.client.ProductClient;
import com.ecommerce.order.dto.CreateOrderRequest;
import com.ecommerce.order.dto.OrderResponse;
import com.ecommerce.order.exception.InsufficientStockException;
import com.ecommerce.order.dto.OrderStatusHistoryResponse;
import com.ecommerce.order.exception.InvalidStatusTransitionException;
import com.ecommerce.order.exception.OrderNotFoundException;
import com.ecommerce.order.model.OrderStatusHistory;
import com.ecommerce.order.repository.OrderStatusHistoryRepository;
import com.ecommerce.order.model.Order;
import com.ecommerce.order.model.OrderItem;
import com.ecommerce.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import com.ecommerce.order.event.OrderCreatedEvent;
import com.ecommerce.order.event.OrderStatusChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final ProductClient productClient;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        List<OrderItem> items = request.getItems().stream().map(itemReq -> {
            var product = productClient.getProduct(itemReq.getProductId());
            if (product.getStockQuantity() < itemReq.getQuantity()) {
                throw new InsufficientStockException(itemReq.getProductId(), product.getStockQuantity());
            }
            BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(itemReq.getQuantity()));
            return OrderItem.builder()
                    .productId(itemReq.getProductId())
                    .productName(product.getName())
                    .quantity(itemReq.getQuantity())
                    .unitPrice(product.getPrice())
                    .subtotal(subtotal)
                    .build();
        }).toList();

        BigDecimal total = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Order order = Order.builder()
                .userId(request.getUserId())
                .shippingAddress(request.getShippingAddress())
                .totalAmount(total)
                .build();

        items.forEach(item -> {
            item.setOrder(order);
            order.getItems().add(item);
        });

        Order saved = orderRepository.save(order);
        recordHistory(saved.getId(), null, saved.getStatus());
        eventPublisher.publishEvent(OrderCreatedEvent.from(saved));
        return toResponse(saved);
    }

    public Page<OrderResponse> findByUser(UUID userId, Pageable pageable) {
        return orderRepository.findByUserId(userId, pageable).map(this::toResponse);
    }

    public OrderResponse findById(UUID id) {
        return orderRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Transactional
    public OrderResponse updateStatus(UUID id, Order.OrderStatus status) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new OrderNotFoundException(id));
        Order.OrderStatus previous = order.getStatus();
        if (!previous.canTransitionTo(status)) {
            throw new InvalidStatusTransitionException(previous, status);
        }
        order.setStatus(status);
        Order saved = orderRepository.save(order);
        recordHistory(saved.getId(), previous, status);
        eventPublisher.publishEvent(new OrderStatusChangedEvent(
                saved.getId(), saved.getUserId(), previous, saved.getStatus()));
        return toResponse(saved);
    }

    public List<OrderStatusHistoryResponse> findHistory(UUID id) {
        if (!orderRepository.existsById(id)) {
            throw new OrderNotFoundException(id);
        }
        return historyRepository.findByOrderIdOrderByChangedAtAsc(id).stream()
                .map(h -> new OrderStatusHistoryResponse(h.getFromStatus(), h.getToStatus(), h.getChangedAt()))
                .toList();
    }

    private void recordHistory(UUID orderId, Order.OrderStatus from, Order.OrderStatus to) {
        historyRepository.save(OrderStatusHistory.builder()
                .orderId(orderId).fromStatus(from).toStatus(to).build());
    }

    private OrderResponse toResponse(Order order) {
        List<OrderResponse.OrderItemResponse> itemResponses = order.getItems().stream()
                .map(item -> OrderResponse.OrderItemResponse.builder()
                        .productId(item.getProductId())
                        .productName(item.getProductName())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .subtotal(item.getSubtotal())
                        .build())
                .toList();

        return OrderResponse.builder()
                .id(order.getId())
                .userId(order.getUserId())
                .items(itemResponses)
                .status(order.getStatus())
                .totalAmount(order.getTotalAmount())
                .shippingAddress(order.getShippingAddress())
                .createdAt(order.getCreatedAt())
                .build();
    }
}
