package com.motogear.dropshopback.shop.payment.service;

import com.motogear.dropshopback.config.StripeProperties;
import com.motogear.dropshopback.shop.catalog.domain.Product;
import com.motogear.dropshopback.shop.order.dto.OrderResponse;
import com.motogear.dropshopback.shop.order.service.OrderPricingService;
import com.motogear.dropshopback.shop.order.service.OrderService;
import com.motogear.dropshopback.shop.shaded.domain.CartShaded;
import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
@Slf4j
public class StripePaymentService {

    private final StripeProperties stripeProperties;
    private final OrderService orderService;
    private final OrderPricingService orderPricingService;

    @PostConstruct
    void init() {
        Stripe.apiKey = stripeProperties.getApiKey();
    }

    public String createCheckoutSession(Long orderId) {
        if (orderId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El identificador del pedido es obligatorio");
        }
        OrderResponse order = orderService.getOrderForCheckout(orderId);
        OrderPricingService.Quote quote = orderPricingService.quote(order.getCartShadedIds(), order.getUserId());
        BigDecimal shipping = order.getShippingCost();
        if (shipping == null) {
            shipping = orderPricingService.legacyShipping(quote.subtotal());
        } else if (quote.subtotal().add(shipping).compareTo(order.getTotal()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El precio de los productos ha cambiado. Crea un pedido nuevo para actualizar el importe.");
        }

        try {
            String successUrl = stripeProperties.getCheckoutSuccessUrl();
            String cancelUrl = stripeProperties.getCheckoutCancelUrl();
            cancelUrl+="/" + order.getId();

            // Construir los line items
            SessionCreateParams.Builder paramsBuilder = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.PAYMENT)
                    .setSuccessUrl(successUrl)
                    .setCancelUrl(cancelUrl)
                    .addPaymentMethodType(SessionCreateParams.PaymentMethodType.CARD)
                    .putMetadata("orderId", order.getId().toString())
                    .putMetadata("userId", order.getUserId().toString());

            for (OrderPricingService.Line line : quote.lines()) {
                paramsBuilder.addLineItem(buildLineItem(line));
            }
            if (shipping.signum() > 0) {
                paramsBuilder.addLineItem(buildShippingLineItem(shipping));
            }

            SessionCreateParams params = paramsBuilder.build();
            Session session = Session.create(params);

            log.info("Sesión de Stripe creada exitosamente para orden #{}", order.getId());
            return session.getUrl();

        } catch (StripeException e) {
            log.error("Error creando sesión de Stripe para orden #{}: {}", order.getId(), e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No se pudo iniciar el pago con Stripe");
        }
    }

    private SessionCreateParams.LineItem buildLineItem(OrderPricingService.Line line) {
        Product product = line.product();
        CartShaded cartItem = line.item();
        BigDecimal price = line.unitPrice();
        // Convertir el precio a céntimos
        long priceInCents = price.movePointRight(2).longValueExact();

        // Construir el nombre del producto (incluyendo variante si existe)
        String productName = product.getName();

        // Construir descripción del producto (usar details)
        String description = "";
        if (cartItem.getVariant() != null) {
            description = "Opcion: " + cartItem.getVariant();
        }else {
            description="Detalles: ";
            description=product.getDetails()!=null ? product.getDetails() : "sin detalles";
        }

        var productDataBuilder = SessionCreateParams.LineItem.PriceData.ProductData.builder()
                .setName(productName);
        if (!description.isBlank()) {
            productDataBuilder.setDescription(description);
        }

        return SessionCreateParams.LineItem.builder()
                .setQuantity((long) cartItem.getQuantity())
                .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("eur")
                                .setUnitAmount(priceInCents)
                                .setProductData(productDataBuilder.build())
                                .build()
                )
                .build();
    }

    private SessionCreateParams.LineItem buildShippingLineItem(BigDecimal shippingCost) {
        long shippingCostInCents = shippingCost.movePointRight(2).longValueExact();

        return SessionCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(
                        SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("eur")
                                .setUnitAmount(shippingCostInCents)
                                .setProductData(
                                        SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                                .setName("Gastos de envío")
                                                .setDescription("Envío estándar")
                                                .build()
                                )
                                .build()
                )
                .build();
    }
    public Long getPaidOrderId(String sessionId) throws StripeException {
        Session session = Session.retrieve(sessionId);
        return getPaidOrderId(session);
    }

    public Long getPaidOrderId(Session session) {
        if (!"paid".equalsIgnoreCase(session.getPaymentStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El pago todavía no está confirmado");
        }

        String orderId = session.getMetadata().get("orderId");
        if (orderId == null || orderId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sesión no contiene una orden válida");
        }

        try {
            return Long.parseLong(orderId);
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sesión contiene una orden inválida");
        }

    }
}
