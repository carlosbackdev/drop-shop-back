package com.motogear.dropshopback.shop.order.service;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.motogear.dropshopback.shop.catalog.domain.Product;
import com.motogear.dropshopback.shop.catalog.repository.ProductRepository;
import com.motogear.dropshopback.shop.checkout.repository.CheckoutRepository;
import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.domain.OrderShippingAddress;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.shaded.domain.CartShaded;
import com.motogear.dropshopback.shop.shaded.repository.CartShadedRepository;
import com.motogear.dropshopback.users.domain.User;
import com.motogear.dropshopback.users.dtd.AdminUserSummary;
import com.motogear.dropshopback.users.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderQuery {
    private final OrderService orderService;
    private final UserRepository userRepository;
    private final CheckoutRepository checkoutRepository;
    private final CartShadedRepository cartShadedRepository;
    private final ProductRepository productRepository;

    public List<OrderSummary> byStatus(OrderStatus status) {
        List<Order> orders = orderService.listAllOrdersByStatus(status);
        List<Long> userIds = orders.stream().map(Order::getUserId).distinct().toList();
        Map<Long, AdminUserSummary> customers = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, AdminUserSummary::from));

        return orders.stream()
                .sorted(Comparator.comparing(Order::getCreatedAt).thenComparing(Order::getId).reversed())
                .map(order -> new OrderSummary(OrderResponse.from(order), customers.get(order.getUserId())))
                .toList();
    }

    public OrderDetail byId(Long id) {
        Order order = orderService.getOrderForSystem(id);
        AdminUserSummary customer = userRepository.findById(order.getUserId())
                .map(AdminUserSummary::from).orElse(null);
        OrderShippingAddress address = order.getShippingAddress();
        if (address == null) {
            address = checkoutRepository.findByIdAndUserId(order.getCheckoutId(), order.getUserId())
                    .map(OrderShippingAddress::from).orElse(null);
        }

        Map<Long, CartShaded> cartItems = cartShadedRepository.findAllById(order.getCartShadedIds()).stream()
                .filter(item -> order.getUserId().equals(item.getUserId()))
                .collect(Collectors.toMap(CartShaded::getId, Function.identity()));
        List<Long> productIds = cartItems.values().stream().map(CartShaded::getProductId).distinct().toList();
        Map<Long, Product> products = productRepository.findAllById(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<OrderItem> items = order.getCartShadedIds().stream()
                .map(itemId -> OrderItem.from(itemId, cartItems.get(itemId), products))
                .toList();

        return new OrderDetail(OrderResponse.from(order), customer, address, order.getTrackingUrl(),
                order.getShipmentEmailSentAt(), items);
    }

    public record OrderSummary(@JsonUnwrapped OrderResponse order, AdminUserSummary customer) {}

    public record OrderDetail(@JsonUnwrapped OrderResponse order, AdminUserSummary customer,
                              OrderShippingAddress shippingAddress, String trackingUrl,
                              LocalDateTime shipmentEmailSentAt, List<OrderItem> items) {}

    public record OrderItem(Long id, Long productId, String name, String variant, Integer quantity) {
        static OrderItem from(Long id, CartShaded cartItem, Map<Long, Product> products) {
            if (cartItem == null) {
                return new OrderItem(id, null, null, null, null);
            }
            Product product = products.get(cartItem.getProductId());
            return new OrderItem(id, cartItem.getProductId(), product == null ? null : product.getName(),
                    cartItem.getVariant(), cartItem.getQuantity());
        }
    }
}
