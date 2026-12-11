package com.motogear.dropshopback.shop.order.dto;

import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Value
@Builder
@Schema(description = "Respuesta con información de una orden")
public class OrderResponse {
    Long id;
    Long userId;
    Long checkoutId;
    List<Long> cartShadedIds;
    OrderStatus status;
    BigDecimal total;
    BigDecimal shippingCost;
    String notes;
    LocalDateTime createdAt;
    LocalDateTime updatedAt;

    public static OrderResponse from(Order order) {
        return OrderResponse.builder()
                .id(order.getId())
                .userId(order.getUserId())
                .checkoutId(order.getCheckoutId())
                .cartShadedIds(List.copyOf(order.getCartShadedIds()))
                .status(order.getStatus())
                .total(order.getTotal())
                .shippingCost(order.getShippingCost())
                .notes(order.getNotes())
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }
}
