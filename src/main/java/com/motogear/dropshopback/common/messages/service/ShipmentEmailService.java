package com.motogear.dropshopback.common.messages.service;

import com.motogear.dropshopback.common.messages.event.FormatterEmailShipped;
import com.motogear.dropshopback.common.messages.mail.MailService;
import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.domain.OrderShippingAddress;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import com.motogear.dropshopback.shop.order.service.OrderService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShipmentEmailService {
    private final OrderService orderService;
    private final MailService mailService;
    private final FormatterEmailShipped formatter;
    private final EntityManager entityManager;

    @Transactional
    public void sendPending(Long orderId) {
        Order order = orderService.getOrderForUpdate(orderId);
        // Open EntityManager in View may still hold the order from the status update.
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        if (order.getStatus() != OrderStatus.SHIPPED && order.getStatus() != OrderStatus.DELIVERED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El pedido todavía no se ha enviado");
        }
        if (order.getShipmentEmailSentAt() != null) {
            return;
        }

        OrderShippingAddress address = order.getShippingAddress();
        if (order.getTrackingUrl() == null || address == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El pedido no tiene enlace o dirección de envío");
        }

        String subject = "Tu pedido #" + orderId + " ha sido enviado";
        String body = formatter.buildShippedEmailBody(address.customerName(), address.customerEmail(), order, address, null);
        String text = formatter.buildShippedEmailText(address.customerName(), order, address, null);
        try {
            mailService.sendEmail(address.customerEmail(), subject, text, body);
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el aviso de envío del pedido #{}", orderId, e);
            return;
        }
        order.setShipmentEmailSentAt(LocalDateTime.now());
    }
}
