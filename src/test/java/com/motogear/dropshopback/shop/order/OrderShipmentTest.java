package com.motogear.dropshopback.shop.order;

import com.motogear.dropshopback.common.messages.event.FormatterEmailShipped;
import com.motogear.dropshopback.common.messages.mail.MailService;
import com.motogear.dropshopback.common.messages.service.ShipmentEmailService;
import com.motogear.dropshopback.shop.checkout.domain.Checkout;
import com.motogear.dropshopback.shop.checkout.repository.CheckoutRepository;
import com.motogear.dropshopback.shop.order.domain.Order;
import com.motogear.dropshopback.shop.order.domain.OrderShippingAddress;
import com.motogear.dropshopback.shop.order.domain.OrderStatus;
import com.motogear.dropshopback.shop.order.repository.OrderRepository;
import com.motogear.dropshopback.shop.order.service.OrderService;
import com.motogear.dropshopback.shop.order.service.OrderPricingService;
import com.motogear.dropshopback.users.service.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderShipmentTest {
    private static final String TRACKING = "https://carrier.example/15?a=1&b=2";
    private static final String EMAIL = "cliente@example.com";
    private final OrderRepository orders = mock(OrderRepository.class);
    private final CheckoutRepository checkouts = mock(CheckoutRepository.class);
    private final MailService mail = mock(MailService.class);
    private final OrderService orderService = new OrderService(orders, checkouts, mock(UserService.class), mock(OrderPricingService.class));
    private final FormatterEmailShipped formatter = new FormatterEmailShipped();
    private final ShipmentEmailService emailService = new ShipmentEmailService(
            orderService, mail, formatter, mock(EntityManager.class));

    @BeforeEach
    void setUpFormatter() {
        ReflectionTestUtils.setField(formatter, "storeName", "MotoGear");
        ReflectionTestUtils.setField(formatter, "storeUrl", "https://motogear.es");
        ReflectionTestUtils.setField(formatter, "supportEmail", "soporte@example.com");
        ReflectionTestUtils.setField(formatter, "storeLogoUrl", "https://motogear.es/logo.png");
    }

    @Test
    void guardaLaDireccionDelCheckoutDeUnPedidoAnterior() {
        Order order = Order.builder().id(15L).userId(10L).checkoutId(21L).status(OrderStatus.PROCESSING).build();
        Checkout checkout = Checkout.builder().customerName("Ana").customerEmail(EMAIL)
                .address("Calle Mayor 10").postalCode("28013").city("Madrid").country("España").build();
        when(orders.findByIdForUpdate(15L)).thenReturn(Optional.of(order));
        when(checkouts.findByIdAndUserId(21L, 10L)).thenReturn(Optional.of(checkout));
        when(orders.save(order)).thenReturn(order);

        Order shipped = orderService.shipWithTracking(15L, TRACKING, null);

        assertThat(shipped.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(shipped.getTrackingUrl()).isEqualTo(TRACKING);
        assertThat(shipped.getShippingAddress().address()).isEqualTo("Calle Mayor 10");
        assertThat(shipped.getShippedAt()).isNotNull();
    }

    @Test
    void rechazaUnaUrlQueNoSeaHttp() {
        assertThatThrownBy(() -> orderService.shipWithTracking(15L, "javascript:alert(0)", null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400 BAD_REQUEST");
        verifyNoInteractions(orders);
    }

    @Test
    void elCorreoLlevaLaDireccionYElEnlaceYElAvisoSePuedeReintentar() {
        var address = new OrderShippingAddress("Ana", EMAIL, "Calle Mayor 10", "Madrid", "España", "28013", null);
        Order order = Order.builder().id(15L).status(OrderStatus.SHIPPED).shippingAddress(address).trackingUrl(TRACKING).build();
        when(orders.findByIdForUpdate(15L)).thenReturn(Optional.of(order));
        doThrow(new IllegalStateException("SMTP no disponible")).doNothing()
                .when(mail).sendEmail(eq(EMAIL), any(), any(), any());

        emailService.sendPending(15L);
        assertThat(order.getShipmentEmailSentAt()).isNull();
        emailService.sendPending(15L);
        assertThat(order.getShipmentEmailSentAt()).isNotNull();
        emailService.sendPending(15L);

        verify(mail, times(2)).sendEmail(eq(EMAIL), eq("Tu pedido #15 ha sido enviado"),
                contains("Calle Mayor 10"), contains("Calle Mayor 10"));
        verify(mail, times(2)).sendEmail(eq(EMAIL), any(),
                contains(TRACKING), contains("https://carrier.example/15?a=1&amp;b=2"));
    }
}
