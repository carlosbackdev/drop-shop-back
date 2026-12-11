package com.motogear.dropshopback.shop.order.web;

import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import com.motogear.dropshopback.shop.order.dto.CreateOrderRequest;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.order.dto.UpdateOrderStatusRequest;
import com.motogear.dropshopback.common.messages.service.ShipmentEmailService;
import com.motogear.dropshopback.shop.order.service.AdminOrderQuery;
import com.motogear.dropshopback.shop.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders/admin")
@RequiredArgsConstructor
@Tag(name = "Órdenes", description = "Gestión de órdenes de compra")
public class OrderAdminController {

    private final OrderService orderService;
    private final AdminOrderQuery orderQuery;
    private final ShipmentEmailService shipmentEmailService;


    @GetMapping("/status/{status}")
    @Operation(summary = "Listar órdenes por estado")
    public List<AdminOrderQuery.OrderSummary> listOrdersByStatus(@PathVariable OrderStatus status) {
        return orderQuery.byStatus(status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener una orden específica")
    public AdminOrderQuery.OrderDetail getOrder(@PathVariable Long id) {
        return orderQuery.byId(id);
    }

    @PostMapping("/create")
    @Operation(summary = "Crear una nueva orden")
    public ResponseEntity<OrderResponse> createOrder(@Valid @RequestBody CreateOrderRequest request, Long userId) {
        Order created = orderService.createOrderBySystem(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.from(created));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Actualizar el estado de una orden")
    public AdminOrderQuery.OrderDetail updateOrderStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        if (request.getStatus() == OrderStatus.SHIPPED) {
            orderService.shipWithTracking(id, request.getTrackingUrl(), request.getNotes());
            shipmentEmailService.sendPending(id);
        } else {
            orderService.updateOrderStatusBySystem(id, request);
        }
        return orderQuery.byId(id);
    }

    @PostMapping("/{id}/shipment-email")
    public AdminOrderQuery.OrderDetail retryShipmentEmail(@PathVariable Long id) {
        shipmentEmailService.sendPending(id);
        return orderQuery.byId(id);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una orden (solo si está Penditente o Cancelada)")
    public ResponseEntity<Void> deleteOrder(@PathVariable Long id) {
        orderService.deleteOrderByAdmin(id);
        return ResponseEntity.ok().build();
    }
}
